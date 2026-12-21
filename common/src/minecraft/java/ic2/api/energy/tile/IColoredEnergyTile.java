package ic2.api.energy.tile;

import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;

/**
 * A painted cable only connects to a matching or uncoloured face.
 * Return null for an uncoloured face. A neutral cable connects to every colour.
 */
@FunctionalInterface
public interface IColoredEnergyTile {
    DyeColor getColor(Direction side);
}
