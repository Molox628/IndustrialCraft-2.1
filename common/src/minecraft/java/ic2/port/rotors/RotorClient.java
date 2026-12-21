package ic2.port.rotors;

import dev.architectury.event.events.client.ClientTooltipEvent;
import dev.architectury.registry.client.gui.MenuScreenRegistry;
import dev.architectury.registry.client.rendering.BlockEntityRendererRegistry;
import ic2.port.generation.GeneratorEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public final class RotorClient {
    public static void register() {
        RotorMenu.type.listen(type -> MenuScreenRegistry.registerScreenFactory(type, RotorScreen::new));
        RotorContent.machine.listen(type -> BlockEntityRendererRegistry.<RotorEntity, RotorRenderer.State>register(
                type, context -> new RotorRenderer<>(false)));
        ClientTooltipEvent.ITEM.register((stack, lines, context, flag) -> {
            if (!(stack.getItem() instanceof RotorContent.RotorItem)) return;
            var player = Minecraft.getInstance().player;
            if (player == null || !(player.containerMenu instanceof RotorMenu menu)) return;
            boolean fits = RotorEntity.accepted(stack, menu.water) != null;
            lines.add(Component.translatable("rotor.ic2.fitsin." + fits)
                    .withStyle(fits ? ChatFormatting.GREEN : ChatFormatting.RED));
        });
    }

    public static void registerMill(BlockEntityType<GeneratorEntity> type) {
        BlockEntityRendererRegistry.<GeneratorEntity, RotorRenderer.State>register(
                type, context -> new RotorRenderer<>(true));
    }

    private RotorClient() {}
}
