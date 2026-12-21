package ic2probe;

import com.mojang.blaze3d.vertex.PoseStack;
import ic2.port.energy.EnergizedItem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;

/** Test mod only. Read the baked transform chosen for each hand from the actual item renderer. */
final class HandPoses {
    static final List<ItemDisplayContext> VIEWS = List.of(ItemDisplayContext.FIRST_PERSON_LEFT_HAND,
            ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, ItemDisplayContext.THIRD_PERSON_LEFT_HAND,
            ItemDisplayContext.THIRD_PERSON_RIGHT_HAND);

    static void capture(Minecraft mc, List<ItemStack> items) throws Exception {
        int rows=0;
        try (var writer = Files.newBufferedWriter(Path.of("hand-poses.tsv"))) {
            writer.write("index\tview\tmodel\tm00\tm01\tm02\tm03\tm10\tm11\tm12\tm13\tm20\tm21\tm22\tm23\n");
            for(int i=0;i<items.size();i++) for(var view : VIEWS) {
                ItemStack stack = items.get(i).copy();
                var state = new ItemStackRenderState();
                mc.getItemModelResolver().updateForLiving(state,stack,view,mc.player);
                var matrix=checkLayers(state,stack,view);
                StringBuilder line = new StringBuilder(i+"\t"+view.name()+"\t"+BuiltInRegistries.ITEM.getKey(stack.getItem()));
                for(int row=0;row<3;row++) for(int col=0;col<4;col++) {
                    float value=matrix.get(col,row);
                    if(!Float.isFinite(value)) throw new AssertionError("Non-finite pose "+stack+" in "+view);
                    line.append('\t').append(value);
                }
                writer.write(line.append('\n').toString());
                rows++;
            }
        }
        if(rows!=2512) throw new AssertionError("Unexpected hand pose count "+rows);
        System.out.println("IC2_HAND_POSES_PASS "+rows);
        batteries(mc, items);
        modes(mc);
    }

    private static void modes(Minecraft mc) throws Exception {
        int rows=0;
        String[] faces={"","_down","_up","_north","_south","_west","_east"};
        try (var writer=Files.newBufferedWriter(Path.of("mode-icons.tsv"))) {
            writer.write("item\tmode\tsprite\n");
            for(String name:List.of("nano_saber","ejector_upgrade","advanced_ejector_upgrade","pulling_upgrade",
                    "advanced_pulling_upgrade","fluid_ejector_upgrade","fluid_pulling_upgrade")) {
                var id=Identifier.fromNamespaceAndPath("ic2",name);
                var item=BuiltInRegistries.ITEM.getOptional(id).orElseThrow();
                boolean saber=name.equals("nano_saber");
                for(int value=0;value<=(saber?1:6);value++) {
                    final int mode=value;
                    var stack=new ItemStack(item);
                    if(saber) EnergizedItem.addCraftingCharge(stack,160000);
                    CustomData.update(DataComponents.CUSTOM_DATA,stack,tag -> {
                        if(saber) {
                            tag.putBoolean("active",mode==1);
                            tag.putInt("ic2Mode",1-mode);
                        } else tag.putByte("dir",(byte)mode);
                    });
                    String expected=name+(saber ? mode==1?"_active":"" : faces[mode]);
                    String sprite=modeSprite(mc,stack,ItemDisplayContext.GUI,expected);
                    // Deliberately contradict the item state with the old cached hint.
                    stack.set(DataComponents.CUSTOM_MODEL_DATA,new CustomModelData(
                            List.of((float)((mode+1)%7)),List.of(mode==0),List.of(),List.of()));
                    for(var view:VIEWS) modeSprite(mc,stack,view,expected);
                    modeSprite(mc,stack,ItemDisplayContext.GUI,expected);
                    writer.write(id+"\t"+mode+"\t"+sprite.replace("_upgrade","")+"\n");
                    rows++;
                }
                var legacy=new ItemStack(item);
                if (saber) {
                    CustomData.update(DataComponents.CUSTOM_DATA,legacy,tag -> tag.putInt("ic2Mode",1));
                    modeSprite(mc,legacy,ItemDisplayContext.GUI,"nano_saber_active");
                } else for(int dir:new int[]{-1,7}) {
                    CustomData.update(DataComponents.CUSTOM_DATA,legacy,tag -> tag.putByte("dir",(byte)dir));
                    modeSprite(mc,legacy,ItemDisplayContext.GUI,name);
                }
            }
        }
        if(rows!=44) throw new AssertionError("Unexpected mode count "+rows);
        System.out.println("IC2_MODE_ICONS_PASS "+rows);
    }

    private static String modeSprite(Minecraft mc, ItemStack stack, ItemDisplayContext view, String expected) {
        var before=stack.copy();
        var state=new ItemStackRenderState();
        mc.getItemModelResolver().updateForLiving(state,stack,view,mc.player);
        var material=state.pickParticleMaterial(RandomSource.create(1L));
        String actual=material==null?"missing":material.sprite().contents().name().toString();
        if(!("ic2:item/"+expected).equals(actual)) throw new AssertionError(view+" expected "+expected+" received "+actual);
        if(!ItemStack.matches(before,stack)) throw new AssertionError("Model changed "+expected);
        return actual.substring(actual.lastIndexOf('/')+1);
    }

    private static void batteries(Minecraft mc, List<ItemStack> items) throws Exception {
        int rows=0;
        try (var writer=Files.newBufferedWriter(Path.of("battery-icons.tsv"))) {
            writer.write("item\teu\tsprite\n");
            for (ItemStack original : items) {
                if (!(original.getItem() instanceof EnergizedItem battery) || EnergizedItem.charge(original)!=0) continue;
                var id=BuiltInRegistries.ITEM.getKey(battery);
                int capacity=battery.capacity();
                int[] tests=new int[10];
                int n=1;
                for(int step:new int[]{4,10,17,23}) {
                    int edge=(step*capacity+25)/26;
                    tests[n++]=edge-1;
                    tests[n++]=edge;
                }
                tests[9]=capacity;
                for(int index=0;index<tests.length;index++) {
                    int eu=tests[index], expected=index/2;
                    var stack=original.copy();
                    if(EnergizedItem.addCraftingCharge(stack,eu)!=eu) throw new AssertionError("Charge "+id+" "+eu);
                    String sprite=batterySprite(mc,stack,ItemDisplayContext.GUI,expected);
                    writer.write(id+"\t"+eu+"\t"+sprite+"\n");
                    // Old saves and commands can have missing or stale visual metadata.
                    stack.remove(DataComponents.CUSTOM_MODEL_DATA);
                    batterySprite(mc,stack,ItemDisplayContext.GUI,expected);
                    stack.set(DataComponents.CUSTOM_MODEL_DATA,new CustomModelData(
                            List.of((float)((expected+1)%5)),List.of(),List.of(),List.of()));
                    var before=stack.copy();
                    for(var view:VIEWS) batterySprite(mc,stack,view,expected);
                    if(!ItemStack.matches(before,stack)) throw new AssertionError("Battery display mutated "+id);
                    rows++;
                }
            }
        }
        if(rows!=80) throw new AssertionError("Unexpected battery sample count "+rows);
        System.out.println("IC2_BATTERY_ICONS_PASS "+rows);
    }

    private static String batterySprite(Minecraft mc, ItemStack stack, ItemDisplayContext view, int stage) {
        var state=new ItemStackRenderState();
        mc.getItemModelResolver().updateForLiving(state,stack,view,mc.player);
        var material=state.pickParticleMaterial(RandomSource.create(1L));
        var id=BuiltInRegistries.ITEM.getKey(stack.getItem());
        String actual=material==null?"missing":material.sprite().contents().name().toString();
        String expected="ic2:item/energy/"+id.getPath()+"_"+stage;
        if(!expected.equals(actual)) throw new AssertionError("Battery "+view+" expected "+expected+" received "+actual);
        return actual.substring(actual.lastIndexOf('/')+1);
    }

    static org.joml.Matrix4f checkLayers(ItemStackRenderState state, ItemStack stack, ItemDisplayContext view) {
        try {
            var layers = ItemStackRenderState.class.getDeclaredField("layers");
            var count = ItemStackRenderState.class.getDeclaredField("activeLayerCount");
            var transform = ItemStackRenderState.LayerRenderState.class.getDeclaredMethod("applyTransform",PoseStack.Pose.class);
            layers.setAccessible(true);
            count.setAccessible(true);
            transform.setAccessible(true);
            if (count.getInt(state)<1) throw new AssertionError("No hand layers for "+stack+" in "+view);
            Object[] visible=(Object[])layers.get(state);
            var poses = new PoseStack();
            transform.invoke(visible[0],poses.last());
            // 26.4 folds the centering offset into the transform. Forge applies it after handlePerspective.
            var matrix = poses.last().pose().translate(.5f,.5f,.5f);
            // A second layer must not move away from its shell in either physical hand.
            for(int layer=1;layer<count.getInt(state);layer++) {
                var extra=new PoseStack();
                transform.invoke(visible[layer],extra.last());
                if (!matrix.equals(extra.last().pose().translate(.5f,.5f,.5f),1e-5f))
                    throw new AssertionError("Misaligned item layer "+layer+" for "+stack+" in "+view);
            }
            return matrix;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Unexpected client layer API for "+stack,error);
        }
    }

    private HandPoses() {}
}
