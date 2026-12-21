package ic2.port.devices;

import ic2.port.handheld.HandheldContent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;

/** Toolboxes and containment boxes have different layouts and admissible items. */
final class Toolbox extends Item {
    private final boolean shielded;
    Toolbox(Properties properties) { this(properties, false); }
    Toolbox(Properties properties, boolean shielded) {
        super(properties.stacksTo(1).rarity(Rarity.UNCOMMON).component(DataComponents.CONTAINER, ItemContainerContents.EMPTY));
        this.shielded = shielded;
    }
    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer server && !player.isSpectator())
            HandheldContent.openBox(server, hand, shielded);
        return InteractionResult.SUCCESS;
    }
}
