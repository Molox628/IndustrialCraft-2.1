package ic2.port.materials;

import dev.architectury.event.EventResult;
import dev.architectury.networking.NetworkManager;
import ic2.port.energy.EnergizedItem;
import ic2.port.energy.WireEntity;
import ic2.port.equipment.Wearables;
import ic2.port.materials.Obscuration.Sample;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public final class Obscurator {
    private static final int SCAN = 20_000, PRINT = 5_000;

    @FunctionalInterface public interface Scanner {
        List<Integer> colors(Level level, BlockPos pos, Direction side);
    }
    private static Scanner scanner;
    public static void install(Scanner reader) { scanner = reader; }

    /** Only the client can see the tint layers of the current resource pack. */
    private record Scan(BlockPos pos, Direction side, boolean offhand, List<Integer> colors) implements CustomPacketPayload {
        static final Type<Scan> TYPE = new Type<>(Progression.id("obscurator_scan"));
        static final StreamCodec<ByteBuf, Scan> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Scan::pos, Direction.STREAM_CODEC, Scan::side,
                ByteBufCodecs.BOOL, Scan::offhand,
                ByteBufCodecs.INT.apply(ByteBufCodecs.list(Obscuration.MAX_LAYERS)), Scan::colors, Scan::new);
        @Override public Type<Scan> type() { return TYPE; }
    }

    static void register() {
        NetworkManager.registerC2S(Scan.TYPE, Scan.CODEC, (scan, context) -> context.queue(() -> {
            if (context.getPlayer() instanceof ServerPlayer player) receive(player, scan);
        }));
    }

    private static void receive(ServerPlayer player, Scan scan) {
        if (player.hasDisconnected() || !player.isAlive() || player.isSpectator() || !player.isShiftKeyDown()
                || scan.colors.isEmpty() || scan.colors.size() > Obscuration.MAX_LAYERS) return;
        var level = player.level();
        var stack = player.getItemInHand(scan.offhand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (stack.isEmpty() || !BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(Progression.id("obscurator"))
                || EnergizedItem.charge(stack) < SCAN || !level.isLoaded(scan.pos)
                || !level.mayInteract(player, scan.pos) || !player.mayUseItemAt(scan.pos, scan.side, stack)) return;
        // Bind the request to the server's actual ray hit. Never accept block ids, properties,
        // an item stack or any block-entity tag from the packet.
        if (!(player.pick(player.blockInteractionRange() + .5, 1, false) instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(scan.pos)
                || hit.getDirection() != scan.side) return;
        var sample = new Sample(level.getBlockState(scan.pos), scan.side, scan.colors);
        if (!sample.valid() || sample.equals(Sample.read(stack)) || !Wearables.useInstrument(stack, SCAN, player)) return;
        sample.write(stack);
        player.sendOverlayMessage(sample.state().getBlock().getName());
    }

    static EventResult click(Player player, InteractionHand hand, BlockPos pos, Direction side, ItemStack stack) {
        var level = player.level();
        if (player.isShiftKeyDown()) {
            if (EnergizedItem.charge(stack) < SCAN) return EventResult.pass();
            if (level.isClientSide() && scanner != null) {
                var colors = scanner.colors(level, pos, side);
                if (colors.isEmpty()) return EventResult.pass();
                var sample = new Sample(level.getBlockState(pos), side, colors);
                if (!sample.equals(Sample.read(stack)))
                    NetworkManager.sendToServer(new Scan(pos.immutable(), side, hand == InteractionHand.OFF_HAND, colors));
            }
            return EventResult.interruptTrue();
        }
        if (EnergizedItem.charge(stack) < PRINT) return EventResult.pass();
        var sample = Sample.read(stack);
        if (sample == null) return EventResult.pass();
        if (level.getBlockState(pos).getBlock() instanceof ConstructionWall) {
            if (!level.isClientSide() && ConstructionWall.print(level, pos, side, sample)) Wearables.useInstrument(stack, PRINT, player);
        } else if (level.getBlockEntity(pos) instanceof WireEntity wire && wire.hardened()) {
            if (!level.isClientSide() && wire.print(side, sample)) Wearables.useInstrument(stack, PRINT, player);
        } else return EventResult.pass();
        return EventResult.interruptTrue();
    }

    private Obscurator() {}
}
