package ic2.port.transport;

import ic2.port.fluids.FluidKind;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;

/** Portable metal tanks retain fluid. Only the amount and identity are copied, never the inventory. */
public final class TankItem extends BlockItem {
    private static final FluidKind[] KINDS = FluidKind.values();
    private final int capacity;
    TankItem(Block block, Properties properties, int capacity) {
        super(block,properties);
        this.capacity = capacity;
    }

    public static int code(String fluid) {
        if (fluid.isEmpty()) return 0;
        var type = NativeTank.resolve(fluid);
        return type == Fluids.EMPTY ? -1 : BuiltInRegistries.FLUID.getId(type)+1;
    }

    public static String fluid(int code) {
        if (code == 0) return "";
        var type = code < 0 ? null : BuiltInRegistries.FLUID.byId(code-1);
        return type == null || type == Fluids.EMPTY ? "?" : BuiltInRegistries.FLUID.getKey(type).toString();
    }

    public static FluidKind kind(String name) {
        for (var kind : KINDS) if (kind.id().equals(name)) return kind;
        return null;
    }

    static void restore(ItemStack item, TransportEntity tank, int capacity) {
        var tag = item.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        String id = tag.getStringOr("ic2FluidId","");
        int amount = tag.getIntOr("ic2Amount",0);
        if (amount > 0 && amount <= capacity && !id.isBlank() && Identifier.tryParse(id) != null)
            tank.fill(id,amount,false);
    }

    static Component label(String key,Object... args) {
        return Component.translatable("gui.ic2.transport."+key,args);
    }

    public static List<Component> describe(String id,int amount,int capacity) {
        var lines = new ArrayList<Component>();
        var kind = kind(id);
        if (amount <= 0 || id.isBlank()) lines.add(label("empty"));
        else if (kind != null) lines.add(Component.translatable("fluid.ic2."+kind.path));
        else if (id.equals("minecraft:water") || id.equals("minecraft:lava"))
            lines.add(Component.translatable("block."+id.replace(':','.')));
        else {
            var key = Identifier.tryParse(id);
            lines.add(key == null ? Component.literal(id) : Component.translatableWithFallback(key.toLanguageKey("fluid"),id));
        }
        lines.add(label("amount",amount,capacity));
        lines.add(label(amount <= 0 ? "none" : kind != null && kind.gas ? "gas" : "liquid"));
        return lines;
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                           Consumer<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack,context,display,tooltip,flag);
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        int amount = tag.getIntOr("ic2Amount",0);
        String id = tag.getStringOr("ic2FluidId","");
        if (amount > 0 && amount <= capacity && !id.isBlank()) describe(id,amount,capacity).forEach(tooltip);
        else {
            tooltip.accept(label("capacity",capacity));
            tooltip.accept(label("empty"));
        }
    }
}
