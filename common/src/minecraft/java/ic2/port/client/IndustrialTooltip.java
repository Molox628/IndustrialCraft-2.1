package ic2.port.client;

import dev.architectury.event.events.client.ClientTooltipEvent;
import ic2.port.energy.BlockRating;
import ic2.port.logic.Machine;
import ic2.port.transport.TransportLayout;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Inventory descriptions read item components only. Never look up a machine or load a chunk. */
public final class IndustrialTooltip {
    private IndustrialTooltip() {}

    private static final Map<String,Long> BOXES = Stream.of("wooden","iron","bronze","steel","iridium")
            .map(metal -> metal+"_storage_box")
            .collect(Collectors.toUnmodifiableMap(name -> name, name -> TransportLayout.of(name,false)
                    .cells().stream().filter(c -> c.role()==TransportLayout.Role.STOCK).count()));

    public static void register() {
        ClientTooltipEvent.ITEM.register((stack, lines, context, flag) -> {
            var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (!id.getNamespace().equals("ic2") || lines.isEmpty()) return;
            String name = id.getPath();
            int tier = BlockRating.tier(name);
            if (tier > 0) {
                lines.add(1, Component.translatable("ic2.hud.power_tier",tier));
            } else if (BOXES.containsKey(name)) {
                lines.add(1, label("box.keeps"));
                lines.add(2, label("box.size",BOXES.get(name)));
            } else if (Machine.bladeStrength(id.toString())>0) {
                lines.add(1, label(name));
                lines.add(2, label("blade.hardness",Machine.bladeStrength(id.toString())));
            } else switch (name) {
                case "cutter", "forge_hammer" -> lines.add(1, Component.translatable("ic2.hud.uses_left",
                        Math.max(0,stack.getMaxDamage()-stack.getDamageValue())));
                case "frequency_transmitter" -> lines.add(1, target(stack));
                case "upgrade_kit" -> lines.add(1, label("upgrade_kit"));
                case "coke_kiln" -> lines.addAll(1, List.of(Component.empty(),label("kiln.structure"),
                        Component.empty(),label("kiln.bottom"),Component.empty(),label("kiln.middle"),
                        Component.empty(),label("kiln.top"),Component.empty()));
                case "wrench_new" -> {
                    var options = Minecraft.getInstance().options;
                    lines.addAll(1, List.of(options.keyAttack.getTranslatedKeyMessage().copy().append(":"),
                            label("wrench.mine"),Component.empty(),options.keyUse.getTranslatedKeyMessage().copy().append(":"),
                            label("wrench.rotate"),label("wrench.connect")));
                }
                default -> { }
            }
        });
    }

    private static Component target(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getLong("ic2Target")
                .map(BlockPos::of).map(p -> label("target",p.getX(),p.getY(),p.getZ()))
                .orElseGet(() -> label("untargeted"));
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("ic2.description."+key,args);
    }
}
