package ic2.api.energy;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Main-thread access to the EU network. The persistent registration follows the
 * lifetime of an actual loaded block entity. Re-register after a chunk reload.
 */
public interface IEnergyNet {
    /**
     * Register an endpoint at the physical tile's own position. For a multi-block,
     * pass the same endpoint object from all of its ports. Offers, demand and
     * (if implemented on the endpoint) {@link EnergyLoss.Owner} are shared.
     * Returns false when the tile is absent, removed or a conflicting registration exists.
     */
    default boolean addTile(BlockEntity tile, EnergyNode node) {
        return addTile(tile, node, tile != node && tile instanceof EnergySides physical ? physical : null);
    }

    /** Optional per-port restrictions are intersected with the main endpoint's faces. */
    boolean addTile(BlockEntity tile, EnergyNode node, EnergySides restrictions);

    default <T extends BlockEntity & EnergyNode> boolean addTile(T tile) {
        return addTile(tile, tile);
    }

    /** Stop a prior addTile registration. Cannot remove a different or replacement tile. */
    boolean removeTile(BlockEntity tile);

    /** Last active physical port at this location, or null. Never loads a chunk. */
    EnergyPort getSubTile(ServerLevel level, BlockPos pos);

    /** The node shared by all of this machine's physical ports, or null. */
    default EnergyNode getTile(ServerLevel level, BlockPos pos) {
        EnergyPort port = getSubTile(level, pos);
        return port != null ? port.node() : null;
    }

    /** Statistics for the last completed tick. Null means the port is not registered. */
    NodeStats getNodeStats(ServerLevel level, BlockPos pos);

    default NodeStats getNodeStats(BlockEntity tile) {
        if (!(tile.getLevel() instanceof ServerLevel level)) return null;
        EnergyPort port = getSubTile(level, tile.getBlockPos());
        return port != null && port.owner() == tile ? getNodeStats(level, tile.getBlockPos()) : null;
    }

    default double getPowerFromTier(int tier) { return EnergyNode.powerFromTier(tier); }
    default int getTierFromPower(double eu) { return EnergyNode.voltage(eu); }

    void registerEventReceiver(IEnergyNetEventReceiver receiver);
    void unregisterEventReceiver(IEnergyNetEventReceiver receiver);
}
