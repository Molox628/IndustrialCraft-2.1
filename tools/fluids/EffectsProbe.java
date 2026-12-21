package ic2test.cells;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockEventData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/** Test mod only. Tick the real tiles with the test world frozen. Validate their queued events
 * through BlockState.triggerEvent and a complete vanilla block-event packet round trip. */
final class EffectsProbe {
    private static final BlockPos P = new BlockPos(8,260,8);
    private final ServerLevel world;
    private final Collection<BlockEventData> pending;
    private final List<BlockPos> placed = new ArrayList<>();
    private int packets;

    @SuppressWarnings("unchecked")
    private EffectsProbe(ServerLevel world) throws ReflectiveOperationException {
        this.world = world;
        var field = ServerLevel.class.getDeclaredField("blockEvents");
        field.setAccessible(true);
        pending = (Collection<BlockEventData>)field.get(world);
    }

    static void verify(ServerLevel world) {
        try {
            var probe = new EffectsProbe(world);
            try {
                probe.light();
                probe.activity();
                probe.macerator();
                probe.reactor();
                probe.matter();
                probe.induction();
                probe.teleport();
                probe.tesla();
                System.out.println("IC2_EFFECTS_PACKETS " + probe.packets + " block events, 4 Tesla particles");
            } finally {
                probe.clean();
            }
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("Effects: " + label);
    }

    private static Block block(String name) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("ic2",name)).orElseThrow(() -> new AssertionError(name));
    }

    private void put(BlockPos pos, Block block) {
        check(world.isEmptyBlock(pos), "occupied fixture " + pos);
        placed.add(pos);
        check(world.setBlock(pos,block.defaultBlockState(),Block.UPDATE_CLIENTS), "place " + block);
    }

    private void clean() {
        for (var pos : placed) {
            if (world.getBlockEntity(pos) instanceof Container inventory) inventory.clearContent();
            world.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
        }
        pending.removeIf(event -> placed.contains(event.pos()));
        placed.clear();
    }

    private void change(BlockPos pos, Consumer<CompoundTag> edit) {
        var tile = world.getBlockEntity(pos);
        var tag = tile.saveCustomOnly(world.registryAccess());
        edit.accept(tag);
        tile.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,world.registryAccess(),tag));
    }

    private void tick(BlockPos pos) {
        TankProbe.tick(world,pos,world.getBlockEntity(pos).getType());
    }

    private void event(BlockPos pos, int id, int data) {
        var state = world.getBlockState(pos);
        var signal = new BlockEventData(pos,state.getBlock(),id,data);
        check(pending.remove(signal), "missing " + signal + " queued " + pending);
        check(state.triggerEvent(world,pos,id,data), "block discarded " + signal);
        var codec = ClientboundBlockEventPacket.STREAM_CODEC;
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(),world.registryAccess());
        try {
            codec.encode(buf,new ClientboundBlockEventPacket(pos,state.getBlock(),id,data));
            var decoded = codec.decode(buf);
            check(decoded.getPos().equals(pos) && decoded.getBlock() == state.getBlock()
                    && decoded.getB0()==id && decoded.getB1()==data && !buf.isReadable(), "event codec " + signal);
            packets++;
        } finally {
            buf.release();
        }
    }

    private void light() {
        for (String name : List.of("generator","macerator","iron_furnace","electric_furnace","coke_kiln",
                "matter_generator","teleporter","nuclear_reactor","luminator_flat")) {
            var state = block(name).defaultBlockState();
            check(state.setValue(LIT,false).getLightEmission()==0 &&
                    state.setValue(LIT,true).getLightEmission()==(name.equals("luminator_flat")?15:0), name+" light");
        }
        check(block("pahoehoe_lava").defaultBlockState().getLightEmission()==10, "lava light");
    }

    private void activity() {
        // The random phase only affects when the first window ends. The watermill
        // rotor and its fuel supply are independent of this delayed sound indicator.
        put(P,block("water_generator"));
        change(P,tag -> tag.putInt("ic2Energy",4));
        ((Container)world.getBlockEntity(P)).setItem(0,new ItemStack(Items.WATER_BUCKET));
        for (int i=0; i<257; i++) tick(P);
        var tag = world.getBlockEntity(P).saveCustomOnly(world.registryAccess());
        check(world.getBlockState(P).getValue(LIT) && tag.getIntOr("ic2Energy",0)==4
                && tag.getIntOr("ic2Fuel",0)==500 && tag.getFloatOr("ic2RotorSpeed",0)==20,
                "watermill indicator while full "+tag);
        change(P,nbt -> nbt.putInt("ic2Fuel",0));
        tick(P);
        check(world.getBlockState(P).getValue(LIT), "watermill stopped its delayed indicator immediately");
        for (int i=0; i<512; i++) tick(P);
        tag = world.getBlockEntity(P).saveCustomOnly(world.registryAccess());
        check(!world.getBlockState(P).getValue(LIT) && tag.getIntOr("ic2Energy",0)==4
                && tag.getIntOr("ic2Fuel",1)==0 && tag.getFloatOr("ic2RotorSpeed",1)==0,
                "watermill off after idle window "+tag);
        clean();
    }

    private void macerator() {
        put(P,block("macerator"));
        change(P,tag -> tag.putInt("ic2Energy",500));
        var inventory = (Container)world.getBlockEntity(P);
        inventory.setItem(0,new ItemStack(Items.RAW_COPPER));
        tick(P);
        event(P,114,0);
        inventory.removeItem(0,1);
        tick(P);
        event(P,114,1);
        clean();
    }

    private void reactor() {
        put(P,block("nuclear_reactor"));
        change(P,tag -> tag.putInt("ic2Heat",3500));
        put(P.east(),block("reactor_chamber"));
        put(P.below(),Blocks.REDSTONE_BLOCK);
        var inventory = (Container)world.getBlockEntity(P);
        inventory.setItem(0,new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse("ic2:uranium_fuel_rod")).orElseThrow()));
        tick(P);
        event(P,115,3*4+1);
        check(world.getBlockState(P).getValue(LIT), "reactor inactive");
        var core = (ic2.port.reactor.ReactorEntity)inventory;
        check(core.ownsChamber(P.east()) && !core.ownsChamber(P.north()), "connected chamber");
        put(P.east(2),block("nuclear_reactor"));
        check(!core.ownsChamber(P.east()), "shared chamber");
        check(!world.getBlockState(P).triggerEvent(world,P,116,0), "cross-device marker");
        clean();
    }

    private void matter() {
        put(P,block("matter_generator"));
        change(P,tag -> { tag.putInt("eu",10); tag.putInt("scrap",1); });
        tick(P);
        event(P,117,2);
        tick(P);
        event(P,117,1);
        put(P.below(),Blocks.REDSTONE_BLOCK);
        tick(P);
        event(P,117,0);
        check(!world.getBlockState(P).triggerEvent(world,P,117,3), "unknown matter state");
        clean();
    }

    private void induction() {
        put(P,block("induction_furnace"));
        put(P.below(),Blocks.REDSTONE_BLOCK);
        change(P,tag -> { tag.putInt("eu",100); tag.putInt("heat",300); });
        tick(P);
        check(world.getBlockState(P).getValue(LIT)
                && pending.stream().noneMatch(e -> e.paramA()==118 && P.equals(e.pos())), "silent preheat");
        var inventory = (Container)world.getBlockEntity(P);
        inventory.setItem(0,new ItemStack(Items.RAW_GOLD));
        tick(P);
        event(P,118,1);
        inventory.removeItem(0,1);
        tick(P);
        event(P,118,0);
        clean();
    }

    private void teleport() {
        var dest = P.east(5);
        put(P,block("teleporter"));
        put(dest,block("teleporter"));
        put(P.below(),Blocks.REDSTONE_BLOCK);
        put(dest.below(),Blocks.REDSTONE_BLOCK);
        put(P.west(),block("batbox"));
        change(P,tag -> tag.putLong("ic2Target",dest.asLong()));
        change(dest,tag -> tag.putLong("ic2Target",P.asLong()));
        var pig = EntityTypes.PIG.create(world,EntitySpawnReason.COMMAND);
        pig.setPos(P.getX()+.5,P.getY()+1,P.getZ()+.5);
        pig.setNoAi(true);
        check(world.addFreshEntity(pig),"pig");
        try {
            tick(P);
            check(pending.stream().noneMatch(e -> e.paramA()==116 && placed.contains(e.pos())), "unpaid flash");
            change(P.west(),tag -> tag.putInt("ic2Energy",40000));
            tick(P);
            check(pig.blockPosition().equals(dest.above()), "transport");
            event(P,116,32);
            event(dest,116,32|20);
            for (int left=19; left>=0; left--) {
                tick(dest);
                event(dest,116,left);
            }
            check(!world.getBlockState(P).triggerEvent(world,P,116,21), "invalid arrival timer");
        } finally {
            pig.discard();
        }
        clean();
    }

    private void tesla() {
        put(P,block("tesla_coil"));
        put(P.below(),Blocks.REDSTONE_BLOCK);
        var pig = EntityTypes.PIG.create(world,EntitySpawnReason.COMMAND);
        pig.setNoAi(true);
        pig.setPos(P.getX()+1.5,P.getY()+1,P.getZ()+.5);
        check(world.addFreshEntity(pig),"Tesla target");
        try {
            var packets = new ArrayList<ClientboundLevelParticlesPacket>();
            var profile = new GameProfile(UUID.randomUUID(),"EffectObserver");
            var player = new ServerPlayer(world.getServer(),world,profile,ClientInformation.createDefault());
            player.setPos(P.getX(),P.getY(),P.getZ()+2);
            // Observe the actual vanilla server sends. No connection is opened or registered.
            player.connection = new ServerGamePacketListenerImpl(world.getServer(),new Connection(PacketFlow.SERVERBOUND),
                    player,CommonListenerCookie.createInitial(profile,false)) {
                @Override public void send(Packet<?> packet) {
                    if (packet instanceof ClientboundLevelParticlesPacket particle) packets.add(particle);
                }
            };
            Consumer<CompoundTag> prime = tag -> { tag.putInt("ic2Energy",1601); tag.putInt("ic2Progress",31); };
            change(P,prime);
            world.players().add(player);
            try {
                pig.setPermanentlyInvulnerable(true);
                tick(P);
                check(packets.isEmpty(), "spark on failed shock");
                pig.setPermanentlyInvulnerable(false);
                change(P,prime);
                tick(P);
            } finally {
                world.players().remove(player);
            }
            check(pig.getHealth()==pig.getMaxHealth()-4 && packets.size()==4,"shock and count "+packets.size());
            for (var packet:packets) {
                check(packet.particle() instanceof DustParticleOptions dust && dust.getColor().z()==1
                        && Math.abs(dust.getColor().x()-.1)<.01 && Math.abs(dust.getColor().y()-.1)<.01
                        && packet.overrideLimiter() && packet.count()==1 && Math.abs(packet.x()-pig.getX())<=.5
                        && Math.abs(packet.y()-pig.getY())<=1 && Math.abs(packet.z()-pig.getZ())<=.5,"spark "+packet);
            }
        } finally {
            pig.discard();
        }
        clean();
    }
}
