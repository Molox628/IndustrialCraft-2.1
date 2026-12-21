package ic2.port.crops;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;

final class SeedBag extends Item {
    SeedBag(Properties properties) { super(properties); }

    static ItemStack create(Seed seed) {
        var bag = new ItemStack(CropContent.bag.get());
        write(bag, seed);
        return bag;
    }
    static void write(ItemStack bag, Seed seed) {
        CustomData.update(DataComponents.CUSTOM_DATA, bag, tag -> {
            tag.putString("owner", "ic2");
            tag.putString("id", seed.crop().id());
            tag.putString("crop", seed.crop().id());
            tag.putInt("growth", seed.growth());
            tag.putInt("gain", seed.gain());
            tag.putInt("resistance", seed.resistance());
            tag.putInt("scan", seed.scan());
        });
    }
    static Seed read(ItemStack stack) {
        if (!(stack.getItem() instanceof SeedBag) || stack.getCount() != 1) return null;
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        // Accept the original owner/id pair and the early 26.4 crop field.
        if (!"ic2".equals(tag.getStringOr("owner", "ic2"))) return null;
        String id = tag.getStringOr("crop", tag.getStringOr("id", ""));
        if (!id.equals(tag.getStringOr("id", id))) return null;
        Crop crop = Crop.find(id);
        if (crop == null || CropContent.DISABLED.contains(crop)) return null;
        try {
            return new Seed(crop, tag.getIntOr("growth", 0), tag.getIntOr("gain", 0),
                    tag.getIntOr("resistance", 0), tag.getIntOr("scan", 0));
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static Component stat(String name, ChatFormatting color, int value) {
        return Component.literal(name).withStyle(color)
                .append(Component.literal(" " + value).withStyle(ChatFormatting.GRAY));
    }
    @Override public Component getName(ItemStack stack) {
        var seed = read(stack);
        if (seed == null || seed.scan() == 0)
            return Component.translatable("crop.ic2.seeds",
                    Component.translatable(seed == null ? "crop.ic2.invalid" : "crop.ic2.unknown"));
        return Component.translatable("item.ic2.crop_seed_bag." + seed.crop().id());
    }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                          Consumer<Component> tooltip, TooltipFlag flag) {
        var seed = read(stack);
        if (seed == null || seed.scan() < 4) return;
        tooltip.accept(stat("Gr", ChatFormatting.DARK_GREEN, seed.growth()));
        tooltip.accept(stat("Ga", ChatFormatting.GOLD, seed.gain()));
        tooltip.accept(stat("Re", ChatFormatting.DARK_AQUA, seed.resistance()));
    }
}
