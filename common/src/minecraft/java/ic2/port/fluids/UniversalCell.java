package ic2.port.fluids;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/** Separate ID keeps incomplete and component-bearing cells out of full-bucket recipes. */
public final class UniversalCell extends Item {
    static RegistrySupplier<DataComponentType<Payload>> data;
    static RegistrySupplier<Item> item;

    public record Payload(Fluid fluid, int amount, DataComponentPatch components, boolean autoModel) {
        static final Codec<Payload> CODEC = RecordCodecBuilder.create(i -> i.group(
                BuiltInRegistries.FLUID.byNameCodec().fieldOf("fluid").forGetter(Payload::fluid),
                Codec.intRange(1, 1000).fieldOf("amount").forGetter(Payload::amount),
                DataComponentPatch.CODEC.optionalFieldOf("components", DataComponentPatch.EMPTY).forGetter(Payload::components),
                Codec.BOOL.optionalFieldOf("auto_model", false).forGetter(Payload::autoModel)
        ).apply(i, Payload::new));
    }

    static void register(DeferredRegister<Item> items, Properties properties) {
        var types = DeferredRegister.create("ic2", Registries.DATA_COMPONENT_TYPE);
        data = types.register("cell_contents", () -> DataComponentType.<Payload>builder().persistent(Payload.CODEC).build());
        types.register();
        item = items.register("universal_cell", () -> new UniversalCell(properties));
    }

    UniversalCell(Properties properties) { super(properties.stacksTo(1)); }

    private static Component name(Fluid fluid) {
        if (fluid == Fluids.WATER) return Component.translatable("block.minecraft.water");
        if (fluid == Fluids.LAVA) return Component.translatable("block.minecraft.lava");
        var id = BuiltInRegistries.FLUID.getKey(fluid);
        return Component.translatableWithFallback(id.toLanguageKey("fluid"), id.toString());
    }

    public static Component contents(Fluid fluid, int amount) {
        return amount == 0 ? Component.translatable("ic2.cell.empty")
                : Component.translatable("ic2.cell.contents",name(fluid),amount);
    }

    @Override public Component getName(ItemStack stack) { return Component.translatable("item.ic2.fluid_cell"); }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                          Consumer<Component> lines, TooltipFlag flags) {
        var content = stack.get(data.get());
        if (content != null) lines.accept(contents(content.fluid(),content.amount()));
    }
}
