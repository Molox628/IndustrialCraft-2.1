package ic2.port;

import dev.architectury.registry.CreativeTabRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import ic2.port.catalog.CreativeCatalog;
import ic2.port.fluids.NativeCells;
import ic2.port.crops.CropContent;
import ic2.port.energy.EnergizedItem;
import ic2.port.materials.ConstructionWall;
import java.time.LocalDate;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

public final class IndustrialTab {
    public static final Identifier ID = IndustrialContent.id("ic2");
    public static final boolean SEASONAL = CreativeCatalog.seasonal(LocalDate.now());

    static void register() {
        var tabs=DeferredRegister.create(IndustrialContent.MOD, Registries.CREATIVE_MODE_TAB);
        tabs.register(ID.getPath(), () -> CreativeTabRegistry.create(builder -> builder
                .title(Component.translatable("itemGroup.ic2"))
                .icon(() -> stack(CreativeCatalog.icon(0)))
                .displayItems((flags, output) -> {
                    for (var entry:CreativeCatalog.STACKS) {
                        ItemStack item=make(entry);
                        if (!item.isEmpty()) output.accept(item);
                        if (entry.id().equals("ic2:water_cell")) NativeCells.resolve().addonCells().forEach(output::accept);
                    }
                })));
        tabs.register();
    }

    private static ItemStack stack(String id) {
        var item=BuiltInRegistries.ITEM.getOptional(Identifier.parse(id));
        return item.isEmpty() ? ItemStack.EMPTY : new ItemStack(item.get());
    }

    public static ItemStack seasonalIcon(int frame) { return stack(CreativeCatalog.icon(frame)); }

    private static ItemStack make(CreativeCatalog.Entry entry) {
        if ("seed".equals(entry.kind())) return CropContent.creativeSeed(entry.value());
        if ("wall".equals(entry.kind())) return ConstructionWall.stack(entry.value());
        var stack=stack(entry.id());
        if (stack.isEmpty()) return stack;
        switch (entry.kind()) {
            case "" -> {}
            case "charge" -> {
                int amount=EnergizedItem.addCraftingCharge(stack,entry.amount());
                if (amount==0) return ItemStack.EMPTY;
            }
            case "energy" -> CustomData.update(DataComponents.CUSTOM_DATA,stack,
                    tag -> tag.putInt("ic2StoredEu",entry.amount()));
            case "tank" -> CustomData.update(DataComponents.CUSTOM_DATA,stack,tag -> {
                if ("ic2:foam_sprayer".equals(entry.id())) tag.putInt("ic2Foam",entry.amount()/100);
                else tag.putInt("ic2Tank",entry.amount());
            });
            default -> throw new IllegalArgumentException("Unknown IC2 stack variant "+entry);
        }
        return stack;
    }
    private IndustrialTab() {}
}
