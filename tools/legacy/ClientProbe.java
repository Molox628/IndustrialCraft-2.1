package ic2reference;

import ic2.api.item.ElectricItem;
import ic2.api.item.IC2Items;
import ic2.core.IC2;
import ic2.core.IHasGui;
import ic2.core.block.TileEntityBlock;
import ic2.core.block.type.ResourceBlock;
import ic2.core.item.block.ItemBlockTileEntity;
import ic2.core.item.tool.ItemObscurator;
import ic2.core.model.ModelUtil;
import ic2.core.ref.BlockName;
import ic2.core.ref.TeBlock;
import java.io.File;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms.TransformType;
import javax.vecmath.Matrix4f;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.NonNullList;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameType;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

@Mod(modid="ic2clientreference",version="1.0",clientSideOnly=true,dependencies="required-after:ic2")
public final class ClientProbe {
    private static final BlockPos POS = new BlockPos(8,78,8);
    private boolean launched,iconsDone,obscuratorDone;
    private int next,stage,delay;
    private List<String> machines;
    private volatile boolean finished;
    private volatile Throwable failure;
    private PrintWriter screens,permissions;
    private final NonNullList<ItemStack> samples=NonNullList.create();
    private final NonNullList<ItemStack> masked=NonNullList.create();
    private String current;
    private static final Minecraft MC = Minecraft.getMinecraft();

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) throws Exception {
        if (!Boolean.getBoolean("ic2.captureReference") || !new File("reference.scratch").isFile()) return;
        machines=Files.readAllLines(new File("screens.txt").toPath(),StandardCharsets.UTF_8);
        screens=new PrintWriter("screens.tsv","UTF-8");
        permissions=new PrintWriter("slot-rules.tsv","UTF-8");
        permissions.println("machine\tslot\tx\ty\tclass\tactive\ttake\tlimit\taccepted\terrors");
        screens.println("machine\tclass\twidth\theight\tslots\tcoordinates");
        MinecraftForge.EVENT_BUS.register(this);
    }
    private void catalog() throws Exception {
        NonNullList<ItemStack> items=NonNullList.create();
        ((net.minecraft.creativetab.CreativeTabs)IC2.tabIC2).displayAllRelevantItems(items);
        try(PrintWriter output=new PrintWriter("creative.tsv","UTF-8")) {
            output.println("item\tmeta\tcount\tdata\tlabel");
            for(ItemStack stack:items) if(!stack.isEmpty()) {
                samples.add(stack.copy());
                output.println(stack.getItem().getRegistryName()+"\t"+stack.getMetadata()+"\t"+stack.getCount()
                    +"\t"+(stack.hasTagCompound()?stack.getTagCompound().toString():"")+"\t"
                    +stack.getDisplayName().replace('\t',' ').replace('\n',' '));
            }
        }
        System.out.println("IC2_REFERENCE_CREATIVE "+items.size());
    }
    private void tooltips() throws Exception {
        try(PrintWriter out=new PrintWriter("tooltips.tsv","UTF-8")) {
            out.println("index\tmode\tline\ttext");
            for(int i=0;i<samples.size();i++) for(boolean advanced:new boolean[]{false,true}) {
                ItemStack stack=samples.get(i).copy();
                java.util.List<String> lines=stack.getTooltip(MC.player,
                        advanced ? net.minecraft.client.util.ITooltipFlag.TooltipFlags.ADVANCED
                                 : net.minecraft.client.util.ITooltipFlag.TooltipFlags.NORMAL);
                if(lines.isEmpty()) throw new AssertionError("Empty tooltip "+i);
                for(int n=0;n<lines.size();n++) {
                    String text=net.minecraft.util.text.TextFormatting.getTextWithoutFormattingCodes(lines.get(n));
                    out.println(i+"\t"+(advanced ? "advanced" : "normal")+"\t"+n+"\t"
                            +text.replace('\t',' ').replace('\n',' ').replace('\r',' '));
                }
            }
        }
        System.out.println("IC2_REFERENCE_TOOLTIPS "+samples.size()*2);
    }
    /** Match ForgeHooksClient.handleCameraTransforms, including the mirror for the physical left hand. */
    private void handPoses() throws Exception {
        int rows=0;
        try(PrintWriter out=new PrintWriter("hand-poses.tsv","UTF-8")) {
            out.println("index\tview\tmodel\tm00\tm01\tm02\tm03\tm10\tm11\tm12\tm13\tm20\tm21\tm22\tm23");
            Matrix4f flip=new Matrix4f();
            flip.setIdentity();
            flip.m00=-1;
            for(int i=0;i<samples.size();i++) {
                ItemStack stack=samples.get(i).copy();
                for(TransformType view:new TransformType[]{TransformType.FIRST_PERSON_LEFT_HAND,TransformType.FIRST_PERSON_RIGHT_HAND,
                        TransformType.THIRD_PERSON_LEFT_HAND,TransformType.THIRD_PERSON_RIGHT_HAND}) {
                    org.apache.commons.lang3.tuple.Pair<?,Matrix4f> pose=MC.getRenderItem()
                            .getItemModelWithOverrides(stack,MC.world,MC.player).handlePerspective(view);
                    Matrix4f m=new Matrix4f();
                    m.setIdentity();
                    if(pose.getRight()!=null) m.set(pose.getRight());
                    if(view==TransformType.FIRST_PERSON_LEFT_HAND || view==TransformType.THIRD_PERSON_LEFT_HAND) {
                        m.mul(flip,m);
                        m.mul(m,flip);
                    }
                    StringBuilder line=new StringBuilder(i+"\t"+view.name()+"\t"+stack.getItem().getRegistryName());
                    for(int row=0;row<3;row++) for(int col=0;col<4;col++) line.append('\t').append(m.getElement(row,col));
                    out.println(line);
                    rows++;
                }
            }
        }
        if(rows!=2512) throw new AssertionError("Unexpected hand pose count "+rows);
        System.out.println("IC2_REFERENCE_HANDS "+rows);
        batteryIcons();
        modeIcons();
    }

    private void modeIcons() throws Exception {
        int rows=0;
        try(PrintWriter out=new PrintWriter("mode-icons.tsv","UTF-8")) {
            out.println("item\tmode\tsprite");
            for(String name:new String[]{"nano_saber","ejector","advanced_ejector","pulling",
                    "advanced_pulling","fluid_ejector","fluid_pulling"}) {
                boolean saber=name.equals("nano_saber");
                for(int mode=0;mode<=(saber?1:6);mode++) {
                    ItemStack sample=saber?charged(name,160000):IC2Items.getItem("upgrade",name).copy();
                    net.minecraft.nbt.NBTTagCompound data=ic2.core.util.StackUtil.getOrCreateNbtData(sample);
                    if(saber) data.setBoolean("active",mode==1);
                    else data.setByte("dir",(byte)mode);
                    String sprite=MC.getRenderItem().getItemModelWithOverrides(sample,MC.world,MC.player)
                            .getParticleTexture().getIconName();
                    out.println("ic2:"+name+(saber?"":"_upgrade")+"\t"+mode+"\t"+sprite.substring(sprite.lastIndexOf('/')+1));
                    rows++;
                }
            }
        }
        if(rows!=44) throw new AssertionError("Unexpected mode sprite count "+rows);
        System.out.println("IC2_REFERENCE_MODE_ICONS "+rows);
    }

    /** Test the mesh definition itself with the original charge manager and atlas. */
    private void batteryIcons() throws Exception {
        int rows=0;
        try(PrintWriter out=new PrintWriter("battery-icons.tsv","UTF-8")) {
            out.println("item\teu\tsprite");
            for(ItemStack original:samples) {
                if(!(original.getItem() instanceof ic2.core.item.ItemBattery)
                        || ElectricItem.manager.getCharge(original.copy())!=0) continue;
                int capacity=(int)((ic2.api.item.IElectricItem)original.getItem()).getMaxCharge(original);
                int[] tests=new int[10];
                int n=1;
                for(int step:new int[]{4,10,17,23}) {
                    int edge=(step*capacity+25)/26;
                    tests[n++]=edge-1;
                    tests[n++]=edge;
                }
                tests[9]=capacity;
                for(int eu:tests) {
                    ItemStack sample=original.copy();
                    if(ElectricItem.manager.charge(sample,eu,Integer.MAX_VALUE,true,false)!=eu)
                        throw new AssertionError("Battery charge "+eu+" in "+sample);
                    String sprite=MC.getRenderItem().getItemModelWithOverrides(sample,MC.world,MC.player)
                            .getParticleTexture().getIconName();
                    out.println(original.getItem().getRegistryName()+"\t"+eu+"\t"+sprite.substring(sprite.lastIndexOf('/')+1));
                    rows++;
                }
            }
        }
        if(rows!=80) throw new AssertionError("Unexpected battery sprite count "+rows);
        System.out.println("IC2_REFERENCE_BATTERY_ICONS "+rows);
    }

    private void patternCatalog() throws Exception {
        try (PrintWriter out = new PrintWriter("scanner.tsv","UTF-8")) {
            out.println("index\tpattern\tvalue");
            for (int i=0; i<samples.size(); i++) {
                ItemStack result=ic2.core.uu.UuGraph.find(samples.get(i).copy());
                String pattern=result.isEmpty() ? "empty" : result.getItem().getRegistryName()+"@"
                        +ic2.core.util.StackUtil.getRawMeta(result)+"*1"
                        +(result.hasTagCompound()?result.getTagCompound().toString():"");
                out.println(i+"\t"+pattern+"\t"+(result.isEmpty()?Double.POSITIVE_INFINITY:ic2.core.uu.UuGraph.get(result)));
            }
        }
    }

    private static void place(String name, World world) throws Exception {
        TileEntityBlock tile=TeBlock.valueOf(name).getTeClass().newInstance();
        if (!ItemBlockTileEntity.placeTeBlock(IC2Items.getItem("te",name),null,world,POS,EnumFacing.SOUTH,tile))
            throw new IllegalStateException("place failed: "+name);
    }

    // Give the item one tick to synchronize before using its actual right-click handler.
    private void prepareHeld(World world, EntityPlayer player) throws Exception {
        String id=current.substring(5);
        ItemStack stack=id.endsWith("_upgrade")
                ? IC2Items.getItem("upgrade",id.substring(0,id.length()-8)) : IC2Items.getItem(id);
        if (stack==null || stack.isEmpty()) throw new IllegalArgumentException("Missing item "+id);
        if (id.equals("meter")) place("batbox",world);
        if (id.endsWith("scanner")) {
            ElectricItem.manager.charge(stack,100000,Integer.MAX_VALUE,true,false);
            world.setBlockState(POS.east(),Blocks.DIAMOND_ORE.getDefaultState());
        }
        ((EntityLivingBase)player).setHeldItem(EnumHand.MAIN_HAND,stack);
        player.inventoryContainer.detectAndSendChanges();
    }

    private void schedule(final int operation) {
        finished=false;
        final MinecraftServer server=MC.getIntegratedServer();
        server.addScheduledTask(new Runnable() {
            @Override public void run() {
                try {
                    World world=server.getWorld(0);
                    EntityPlayerMP player=server.getPlayerList().getPlayers().get(0);
                    if (operation==5) {
                        EnumHand hand=handFrame==9?EnumHand.MAIN_HAND:EnumHand.OFF_HAND;
                        ItemStack held=((EntityLivingBase)player).getHeldItem(hand);
                        held.getItem().onItemRightClick(world,player,hand);
                    } else if (operation==4) {
                        equipHands(player,world);
                    } else if (operation==3) {
                        equip(player,world);
                    } else if (operation==0) {
                        for(int x=4;x<13;x++) for(int z=6;z<14;z++)
                            world.setBlockState(new BlockPos(x,77,z),Blocks.STONE.getDefaultState());
                        player.setPositionAndUpdate(8.5,78,11.5);
                        world.setWorldTime(1000L);
                    } else if (operation==1) {
                        world.setBlockToAir(POS);
                        if (next>1 && machines.get(next-2).startsWith("held_")) {
                            ((EntityLivingBase)player).setHeldItem(EnumHand.MAIN_HAND,ItemStack.EMPTY);
                            world.setBlockToAir(POS.east());
                        }
                        if (current.startsWith("held_")) prepareHeld(world,player);
                        else {
                            place(current,world);
                            if (current.equals("nuclear_reactor") && Boolean.getBoolean("ic2.captureGauges")) {
                                for (EnumFacing dir : EnumFacing.VALUES) {
                                    BlockPos pos = POS.offset(dir);
                                    world.setBlockToAir(pos);
                                    TileEntityBlock part=TeBlock.reactor_chamber.getTeClass().newInstance();
                                    if (!ItemBlockTileEntity.placeTeBlock(IC2Items.getItem("te","reactor_chamber"),
                                            null,world,pos,dir,part)) throw new AssertionError("Missing chamber "+dir);
                                }
                            }
                            if (current.equals("scanner")) patternCatalog();
                        }
                    } else if (current.startsWith("held_")) {
                        ItemStack stack=((EntityLivingBase)player).getHeldItem(EnumHand.MAIN_HAND);
                        if (current.equals("held_meter"))
                            stack.getItem().onItemUseFirst(player,world,POS,EnumFacing.SOUTH,0.5F,0.5F,1F,EnumHand.MAIN_HAND);
                        else stack.getItem().onItemRightClick(world,player,EnumHand.MAIN_HAND);
                    } else {
                        if (!IC2.platform.launchGui(player,(IHasGui)world.getTileEntity(POS)))
                            throw new IllegalStateException("cannot open "+current);
                    }
                } catch(Throwable problem) { failure=problem; }
                finally { finished=true; }
            }
        });
    }
    /** Only queries the menu. Each test uses a fresh stack, with the original components and charge. */
    private void testSlot(Slot slot,int index) {
        if (slot.inventory instanceof net.minecraft.entity.player.InventoryPlayer) return;
        StringBuilder yes=new StringBuilder(),errors=new StringBuilder();
        for (int i=0;i<samples.size();i++) {
            try {
                if (!slot.isItemValid(samples.get(i).copy())) continue;
                if (yes.length()!=0) yes.append(',');
                yes.append(i);
            } catch (RuntimeException bad) {
                if (errors.length()!=0) errors.append(',');
                errors.append(i).append('/').append(bad.getClass().getSimpleName());
            }
        }
        permissions.println(current+"\t"+index+"\t"+slot.xPos+"\t"+slot.yPos+"\t"+slot.getClass().getSimpleName()
                +"\t"+slot.isEnabled()+"\t"+slot.canTakeStack(MC.player)+"\t"+slot.getSlotStackLimit()+"\t"+yes+"\t"+errors);
    }
    private void capture(GuiContainer gui) {
        StringBuilder grid=new StringBuilder();
        int index=0;
        for(Slot s:gui.inventorySlots.inventorySlots) {
            testSlot(s,index++);
            if(grid.length()>0) grid.append(';');
            grid.append(s.xPos).append(',').append(s.yPos).append(',').append(s.getClass().getSimpleName());
        }
        screens.println(current+"\t"+gui.getClass().getSimpleName()+"\t"+gui.getXSize()+"\t"+gui.getYSize()+
            "\t"+gui.inventorySlots.inventorySlots.size()+"\t"+grid);
        screens.flush();
        permissions.flush();
        ScreenShotHelper.saveScreenshot(new File("."),current+".png",MC.displayWidth,MC.displayHeight,MC.getFramebuffer());
        System.out.println("IC2_REFERENCE_SCREEN "+current+" "+gui.getClass().getSimpleName());
    }

    private void skip(String reason) {
        System.out.println("IC2_REFERENCE_SKIP "+current+" "+reason);
        if (MC.currentScreen!=null) MC.player.closeScreen();
        stage=1;
        delay=7;
    }

    // Real survival player, original item renderers and the actual GuiOverlayer. No manual GUI drawing.
    private static final String[] EQUIPMENT = {"nano-low","nano","quantum-low","quantum","diamond","attached",
            "goggles","shielded","pack-idle","pack-ready","mounted","marked"};
    private int wearFrame;
    private volatile String expectedArmor;
    private static ItemStack charged(String name, int amount) {
        ItemStack stack = ic2.core.ref.ItemName.valueOf(name).getItemStack();
        if (amount > 0) {
            double accepted = ElectricItem.manager.charge(stack,amount,Integer.MAX_VALUE,true,false);
            if (accepted != amount) throw new AssertionError("Charge "+name+" "+accepted);
        }
        return stack;
    }
    private static String armorState(EntityPlayer player) {
        StringBuilder state=new StringBuilder();
        for (ItemStack stack:player.inventory.armorInventory) {
            state.append(stack.isEmpty() ? "-" : stack.getItem().getRegistryName().toString());
            state.append('/').append((int)ElectricItem.manager.getCharge(stack));
            state.append('/').append(stack.hasTagCompound()?stack.getTagCompound().getShort("HudMode"):0);
            state.append('/').append(stack.hasTagCompound() && stack.getTagCompound().getBoolean("jetpack"));
            state.append(' ');
        }
        return state.toString();
    }

    private void equip(EntityPlayerMP serverPlayer, World world) {
        EntityPlayer player=serverPlayer;
        if (wearFrame==0) {
            for (int x=18;x<=30;x++) for (int z=2;z<=14;z++) {
                world.setBlockState(new BlockPos(x,77,z),Blocks.STONE.getDefaultState());
                if (z==3) for(int y=78;y<84;y++)
                    world.setBlockState(new BlockPos(x,y,z),Blocks.CONCRETE.getDefaultState());
            }
            serverPlayer.setGameType(GameType.SURVIVAL);
            world.setWorldTime(1000L);
        }
        boolean front=wearFrame==6 || wearFrame==7;
        serverPlayer.connection.setPlayerLocation(24.5,78,8.5,front?0:180,0);
        player.inventory.clear();
        List<ItemStack> worn=player.inventory.armorInventory;
        if (wearFrame<4) {
            String prefix=wearFrame<2?"nano_":"quantum_";
            int amount=new int[]{4999,5000,19999,20000}[wearFrame];
            int i=0;
            for (String part:new String[]{"boots","leggings","chestplate","helmet"})
                worn.set(i++,charged(prefix+part,amount));
            worn.get(3).getTagCompound().setShort("HudMode",(short)1);
            if (wearFrame>=2)
                ((net.minecraft.item.ItemArmor)worn.get(2).getItem()).setColor(worn.get(2),11608357);
        } else if (wearFrame==6) {
            worn.set(3,charged("nightvision_goggles",10000));
        } else if (wearFrame==7) {
            int i=0;
            for (String name:new String[]{"rubber_boots","hazmat_leggings","hazmat_chestplate","hazmat_helmet"})
                worn.set(i++,charged(name,0));
        } else {
            if (wearFrame>=8) {
                worn.set(3,charged("nano_helmet",750000));
                worn.get(3).getTagCompound().setShort("HudMode",(short)2);
            }
            if (wearFrame==8 || wearFrame==9) {
                worn.set(2,charged("batpack",wearFrame==8?42123:12123));
                ((EntityLivingBase)player).setHeldItem(EnumHand.MAIN_HAND,charged("drill",wearFrame==8?0:30000));
                ((EntityLivingBase)player).setHeldItem(EnumHand.OFF_HAND,charged("diamond_drill",530));
            } else {
                ItemStack chest=new ItemStack(net.minecraft.init.Items.DIAMOND_CHESTPLATE);
                if (wearFrame!=4) {
                    ic2.core.item.armor.jetpack.JetpackHandler.setJetpackAttached(chest,true);
                    ElectricItem.manager.charge(chest,wearFrame==5?15000:14237,Integer.MAX_VALUE,true,false);
                    if(wearFrame>=10) chest.setItemDamage(12);
                    if(wearFrame==11) chest.getTagCompound().setBoolean("jetpack",true);
                }
                worn.set(2,chest);
            }
        }
        expectedArmor=armorState(player);
        player.inventoryContainer.detectAndSendChanges();
    }

    private void nextWear() {
        current="equipment-"+EQUIPMENT[wearFrame];
        MC.gameSettings.thirdPersonView=wearFrame<=5?1:wearFrame<=7?2:0;
        schedule(3);
        stage=6;
        delay=wearFrame==0 ? 22 : 13;
    }

    private static final String[] HANDS={"hammer-first","hammer-third","wrench-first","wrench-third",
            "sprayer-first","sprayer-third","saber-first","saber-third",
            "box-main","box-main-open","box-off","box-off-open"};
    private int handFrame;

    private void equipHands(EntityPlayerMP serverPlayer, World world) {
        EntityPlayer player=serverPlayer;
        if (handFrame==0) {
            for (int x=18;x<=30;x++) for (int z=2;z<=14;z++) {
                world.setBlockState(new BlockPos(x,77,z),Blocks.STONE.getDefaultState());
                if (z==3) for(int y=78;y<84;y++)
                    world.setBlockState(new BlockPos(x,y,z),Blocks.CONCRETE.getDefaultState());
            }
            serverPlayer.setGameType(GameType.SURVIVAL);
            world.setWorldTime(1000L);
        }
        boolean front=handFrame<8 && handFrame%2==1;
        serverPlayer.connection.setPlayerLocation(24.5,78,8.5,front?0:180,0);
        player.inventory.clear();
        int[] pair=new int[][]{{454,451},{459,460},{453,541},{535,564},{457,457},{-1,457}}[handFrame/2];
        ItemStack main=pair[0]<0?ItemStack.EMPTY:samples.get(pair[0]).copy();
        if (pair[0]==535) main.getTagCompound().setBoolean("active",true);
        ((EntityLivingBase)player).setHeldItem(EnumHand.MAIN_HAND,main);
        ((EntityLivingBase)player).setHeldItem(EnumHand.OFF_HAND,samples.get(pair[1]).copy());
        if(handFrame>=8) player.inventory.mainInventory.set(4,samples.get(457).copy());
        player.inventoryContainer.detectAndSendChanges();
    }

    // Two rows of the same asymmetric IC2 texture. The second simulates a tinted layer.
    // The seventh cell in each row is an unmodified, charged control.
    private void prepareObscurator() {
        ItemStack tool=samples.get(537);
        if (!(tool.getItem() instanceof ItemObscurator) || !tool.hasTagCompound())
            throw new IllegalStateException("Unexpected obscurator in reference catalog");
        net.minecraft.block.state.IBlockState state=BlockName.resource.getBlockState(ResourceBlock.tin_ore);
        for (int color : new int[]{-1,0xff4fd897}) {
            for (EnumFacing side : EnumFacing.values()) {
                ItemObscurator.ObscuredRenderInfo info=ItemObscurator.getRenderInfo(state,side);
                if (info==null || info.uvs.length!=4)
                    throw new IllegalStateException("Expected one intact reference face "+side);
                ItemStack stack=tool.copy();
                net.minecraft.nbt.NBTTagCompound data=stack.getTagCompound();
                data.setString("refBlock","ic2:resource");
                data.setString("refVariant",ModelUtil.getVariant(state));
                data.setByte("refSide",(byte)side.ordinal());
                ItemObscurator.setColorMultipliers(data,new int[]{color});
                if (ItemObscurator.getState(data)!=state || ItemObscurator.getSide(data)!=side)
                    throw new IllegalStateException("Invalid reference sample "+data);
                masked.add(stack);
            }
            masked.add(tool.copy());
        }
    }

    // Draw every sample using the game's actual GUI renderer. The regular survey never enables this.
    private int iconPage=-1;
    private int rendered;
    @SubscribeEvent public void icons(RenderGameOverlayEvent.Post event) {
        if (iconPage<0 || event.getType()!=RenderGameOverlayEvent.ElementType.ALL) return;
        GlStateManager.pushMatrix();
        GlStateManager.disableDepth();
        GlStateManager.disableLighting();
        Gui.drawRect(0,0,480,300,0xff8b8b8b);
        GlStateManager.enableDepth();
        RenderHelper.enableGUIStandardItemLighting();
        int columns=iconPage==3 ? 7 : 20;
        List<ItemStack> entries=iconPage==3 ? masked : samples;
        for (int cell=0;cell<240;cell++) {
            int index=iconPage==3 ? cell : iconPage*240+cell;
            if (index>=entries.size()) break;
            int x=16+(cell%columns)*22, y=16+(cell/columns)*22;
            ItemStack stack=entries.get(index);
            MC.getRenderItem().renderItemAndEffectIntoGUI(stack,x,y);
            MC.getRenderItem().renderItemOverlays(MC.fontRenderer,stack,x,y);
        }
        RenderHelper.disableStandardItemLighting();
        GlStateManager.popMatrix();
        rendered++;
    }

    // Visual fixture only. Change the client copy after the network sync, never the server.
    private static final int[] LEVELS = {0,1,10,25,33,50,67,75,90,99,100};
    private int gaugeFrame, gaugeRenders;

    // Only draw the client-side tank data. These colours make the two liquid boundaries visible
    // independently of the animation frame, even in tanks that process different production fluids.
    private static void testTanks(net.minecraftforge.fluids.FluidTank inlet,
                                  net.minecraftforge.fluids.FluidTank outlet,int percent) {
        inlet.setFluid(percent==0 ? null : new net.minecraftforge.fluids.FluidStack(
                ic2.core.ref.FluidName.coolant.getInstance(),inlet.getCapacity()*percent/100));
        outlet.setFluid(percent==100 ? null : new net.minecraftforge.fluids.FluidStack(
                ic2.core.ref.FluidName.hot_coolant.getInstance(),outlet.getCapacity()*(100-percent)/100));
    }

    // Centre-screen hover over the canner mode button otherwise obscures most of the hot tank.
    // Pass an off-panel pointer to the original screen for gauge captures only, without moving
    // the system cursor or changing the normal tooltip survey.
    @SubscribeEvent
    public void drawGauges(net.minecraftforge.client.event.GuiScreenEvent.DrawScreenEvent.Pre event) {
        if (stage!=5 || !Boolean.getBoolean("ic2.captureGauges") || !(event.getGui() instanceof GuiContainer)) return;
        event.setCanceled(true);
        event.getGui().drawScreen(1,1,event.getRenderPartialTicks());
    }

    @SubscribeEvent
    public void setGaugeValues(TickEvent.RenderTickEvent event) {
        if (stage != 5 || event.phase != TickEvent.Phase.START || !(MC.currentScreen instanceof GuiContainer)) return;
        try {
            GuiContainer gui = (GuiContainer)MC.currentScreen;
            Object tile = ((ic2.core.ContainerBase<?>)gui.inventorySlots).base;
            int value = LEVELS[gaugeFrame];
            if (tile instanceof ic2.core.block.machine.tileentity.TileEntityFermenter) {
                ic2.core.block.machine.tileentity.TileEntityFermenter fermenter =
                            (ic2.core.block.machine.tileentity.TileEntityFermenter)tile;
                testTanks(fermenter.getInputTank(),fermenter.getOutputTank(),value);
                gaugeRenders++;
                return;
            }
            if (tile instanceof ic2.core.block.machine.tileentity.TileEntityCanner) {
                ic2.core.block.machine.tileentity.TileEntityCanner canner =
                        (ic2.core.block.machine.tileentity.TileEntityCanner)tile;
                testTanks(canner.getInputTank(),canner.getOutputTank(),value);
                gaugeRenders++;
                return;
            }
            if (tile instanceof ic2.core.block.reactor.tileentity.TileEntityNuclearReactorElectric) {
                ic2.core.block.reactor.tileentity.TileEntityNuclearReactorElectric reactor =
                        (ic2.core.block.reactor.tileentity.TileEntityNuclearReactorElectric)tile;
                // Visual fixture only. No server reactor is heated or fueled.
                java.lang.reflect.Field mode=reactor.getClass().getDeclaredField("fluidCooled");
                mode.setAccessible(true);
                mode.setBoolean(reactor,true);
                reactor.heat = 100 * value;
                reactor.maxHeat = 10000;
                reactor.EmitHeat = 200;
                reactor.getinputtank().setFluid(value==0 ? null : new net.minecraftforge.fluids.FluidStack(
                        ic2.core.ref.FluidName.coolant.getInstance(),100*value));
                reactor.getoutputtank().setFluid(value==100 ? null : new net.minecraftforge.fluids.FluidStack(
                        ic2.core.ref.FluidName.hot_coolant.getInstance(),100*(100-value)));
                if (reactor.getReactorSize()!=9 || !reactor.isFluidCooled()) throw new AssertionError("Incomplete reactor");
                gaugeRenders++;
                return;
            }
            ic2.core.block.comp.Energy energy = ((TileEntityBlock)tile).getComponent(ic2.core.block.comp.Energy.class);
            energy.forceAddEnergy(energy.getCapacity() * value / 100.0 - energy.getEnergy());
            if (tile instanceof ic2.core.block.generator.tileentity.TileEntityGenerator) {
                ic2.core.block.generator.tileentity.TileEntityGenerator generator =
                        (ic2.core.block.generator.tileentity.TileEntityGenerator)tile;
                generator.totalFuel = 100;
                generator.fuel = value;
            } else if (tile instanceof ic2.core.block.machine.tileentity.TileEntityStandardMachine) {
                java.lang.reflect.Field field = ic2.core.block.machine.tileentity.TileEntityStandardMachine.class
                        .getDeclaredField("guiProgress");
                field.setAccessible(true);
                field.setFloat(tile,value / 100f);
                if (tile instanceof ic2.core.block.machine.tileentity.TileEntityCentrifuge) {
                    ic2.core.block.machine.tileentity.TileEntityCentrifuge centrifuge =
                            (ic2.core.block.machine.tileentity.TileEntityCentrifuge)tile;
                    centrifuge.workheat = 5000;
                    centrifuge.heat = (short)(value * 50);
                }
            } else if (!"batbox".equals(current)) throw new AssertionError(tile);
            if (Math.abs(energy.getFillRatio() - value / 100.0) > 0.000001)
                throw new AssertionError("Gauge did not reach " + value + " percent: " + current);
            gaugeRenders++;
        } catch (Throwable error) { failure=error; }
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || stage<0 || delay-->0) return;
        try {
            if (!launched) {
                if (!(MC.currentScreen instanceof GuiMainMenu)) return;
                launched=true;
                catalog();
                WorldSettings settings=new WorldSettings(42,GameType.CREATIVE,false,false,WorldType.FLAT).enableCommands();
                MC.launchIntegratedServer("IC2Reference","IC2Reference",settings);
                delay=35;
                return;
            }
            if(MC.player==null || MC.world==null || MC.getIntegratedServer()==null) return;
            if(failure!=null) {
                Throwable error=failure;
                failure=null;
                if (!Boolean.getBoolean("ic2.captureSurvey") || stage<2 || stage>=6 || error instanceof Error)
                    throw new RuntimeException(error);
                skip(error.getClass().getSimpleName()+" "+error.getMessage());
                return;
            }
            if(stage>0 && !finished) return;
            switch(stage) {
                case 0:
                    if(Boolean.getBoolean("ic2.capturePoses")) { handPoses(); tooltips(); }
                    ((net.minecraft.entity.Entity)MC.player).rotationYaw=180; ((net.minecraft.entity.Entity)MC.player).rotationPitch=20;
                    schedule(0); stage=1; delay=15; return;
                case 4:
                    if (rendered<3) return;
                    ScreenShotHelper.saveScreenshot(new File("."),iconPage==3?"obscurator.png":"icons-"+iconPage+".png",
                            MC.displayWidth,MC.displayHeight,MC.getFramebuffer());
                    System.out.println(iconPage==3?"IC2_REFERENCE_OBSCURATOR 12":"IC2_REFERENCE_ICONS "+iconPage);
                    rendered=0;
                    if ((++iconPage)*240>=samples.size()) { iconPage=-1; stage=1; }
                    delay=8;
                    return;
                case 1:
                    if (Boolean.getBoolean("ic2.captureIcons") && !iconsDone) {
                        iconsDone=true;
                        iconPage=0; stage=4; delay=12;
                        return;
                    }
                    if (Boolean.getBoolean("ic2.captureObscurator") && !obscuratorDone) {
                        prepareObscurator();
                        obscuratorDone=true;
                        iconPage=3; stage=4; delay=12;
                        return;
                    }
                    if (next==machines.size() && Boolean.getBoolean("ic2.captureEquipment") && wearFrame<EQUIPMENT.length) {
                        nextWear();
                        return;
                    }
                    if (next==machines.size() && Boolean.getBoolean("ic2.captureHands") && handFrame<HANDS.length) {
                        current="hands-"+HANDS[handFrame];
                        MC.gameSettings.thirdPersonView=handFrame<8 && handFrame%2==1?2:0;
                        schedule(4);
                        // The sabre's attack modifier can keep the right hand lowered for 20 ticks.
                        delay=handFrame==0?24:handFrame==6 || handFrame==7?32:15;
                        stage=handFrame==9 || handFrame==11 ? 8 : 7;
                        return;
                    }
                    if(next==machines.size()) {
                        screens.close(); permissions.close(); stage=-1;
                        Files.write(new File("reference.pass").toPath(),Arrays.asList("OK"),StandardCharsets.UTF_8);
                        MC.shutdown();
                        return;
                    }
                    current=machines.get(next++);
                    schedule(1); stage=2; delay=12; return;
                case 2: schedule(2); stage=3; delay=16; return;
                case 3:
                    if(!(MC.currentScreen instanceof GuiContainer)) {
                        if (Boolean.getBoolean("ic2.captureSurvey")) { skip("no screen"); return; }
                        throw new IllegalStateException(current+" expected a GUI: "+MC.currentScreen);
                    }
                    capture((GuiContainer)MC.currentScreen);
                    if (Boolean.getBoolean("ic2.captureGauges")) {
                        gaugeFrame=0; gaugeRenders=0; stage=5; delay=4; return;
                    }
                    MC.player.closeScreen();
                    stage=1; delay=7;
                    return;
                case 8:
                    schedule(5); stage=7; delay=15; return;
                case 7:
                    if ((handFrame==9 || handFrame==11)!=(MC.currentScreen instanceof GuiContainer))
                        throw new AssertionError("Toolbox open state in "+current+" "+MC.currentScreen);
                    ScreenShotHelper.saveScreenshot(new File("."),current+".png",MC.displayWidth,MC.displayHeight,MC.getFramebuffer());
                    System.out.println("IC2_REFERENCE_HAND_FRAME "+current);
                    if (MC.currentScreen instanceof GuiContainer) MC.player.closeScreen();
                    ++handFrame;
                    stage=1;
                    delay=4;
                    return;
                case 6:
                    String actual=armorState(MC.player);
                    if (!actual.equals(expectedArmor)) throw new AssertionError("Equipment state "+actual+" expected "+expectedArmor);
                    ScreenShotHelper.saveScreenshot(new File("."),current+".png",MC.displayWidth,MC.displayHeight,MC.getFramebuffer());
                    System.out.println("IC2_REFERENCE_EQUIPMENT "+current+" "+actual);
                    ++wearFrame;
                    stage=1;
                    delay=2;
                    return;
                case 5:
                    if (gaugeRenders < 3) return;
                    String name = current + "-gauge-" + LEVELS[gaugeFrame];
                    ScreenShotHelper.saveScreenshot(new File("."),name+".png",MC.displayWidth,MC.displayHeight,MC.getFramebuffer());
                    System.out.println("IC2_REFERENCE_GAUGE "+name);
                    gaugeRenders=0;
                    if (++gaugeFrame < LEVELS.length) { delay=4; return; }
                    MC.player.closeScreen();
                    stage=1; delay=7;
            }
        } catch(Throwable error) {
            stage=-1;
            error.printStackTrace();
            System.out.println("IC2_REFERENCE_FAIL "+current);
            MC.shutdown();
        }
    }
}
