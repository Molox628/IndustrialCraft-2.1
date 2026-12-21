package ic2.port.materials;

import ic2.port.energy.ChargeBar;
import dev.architectury.event.EventResult;
import ic2.api.energy.ElectricDevice;
import ic2.port.energy.EnergizedItem;
import ic2.port.equipment.Wearables;
import ic2.port.rotors.Rotor;
import ic2.port.rotors.RotorEntity;
import ic2.port.handheld.HandheldContent;
import net.minecraft.server.level.ServerPlayer;
import ic2.port.generation.GeneratorEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;

final class Instruments {
    static final class Electric extends Item implements ElectricDevice {
        final boolean wind;
        Electric(Properties p,boolean wind) { super(p.stacksTo(1)); this.wind=wind; }
        public int tier() { return wind?1:2; }
        public int transferLimit() { return wind?100:250; }
        public int capacity() { return wind?10000:100000; }
        public boolean canProvideEnergy() { return false; }
        @Override public boolean isBarVisible(ItemStack stack) { return EnergizedItem.charge(stack) < capacity(); }
        @Override public int getBarWidth(ItemStack stack) { return ChargeBar.width(EnergizedItem.charge(stack),capacity()); }
        @Override public int getBarColor(ItemStack stack) { return ChargeBar.color(EnergizedItem.charge(stack),capacity()); }
        @Override public InteractionResult use(Level level,Player player,InteractionHand hand) {
            var stack = player.getItemInHand(hand);
            if (!wind || player.isSpectator() || EnergizedItem.charge(stack)<50) return InteractionResult.PASS;
            if (!level.isClientSide() && Wearables.useInstrument(stack,50,player)) {
                double speed = GeneratorEntity.windAt(level, player.getY());
                player.sendOverlayMessage(Component.translatable("ic2.wind_meter.info", roundWind(speed)));
            }
            return InteractionResult.SUCCESS;
        }
        private static float roundWind(double speed) {
            return Math.round(Math.max(0, speed) * 100) / 100f;
        }
        EventResult measure(Player player,ItemStack stack,BlockPos pos,Identifier machine) {
            if (player.isShiftKeyDown() || EnergizedItem.charge(stack)<50) return EventResult.pass();
            var level = player.level();
            int obstructions;
            double speed;
            if (machine.equals(Progression.id("wind_kinetic_generator")) && level.getBlockEntity(pos) instanceof RotorEntity rotor) {
                if (level.isClientSide()) return EventResult.interruptTrue();
                var readout = rotor.windReading();
                if (readout.status() == Rotor.Status.BLOCKED || readout.status() == Rotor.Status.MISSING) {
                    player.sendOverlayMessage(Component.translatable(readout.status() == Rotor.Status.MISSING
                            ? "ic2.wind_meter.info.rotor.none" : "ic2.wind_meter.info.rotor.blocked"));
                    return EventResult.interruptFalse();
                }
                if (!Wearables.useInstrument(stack,50,player)) return EventResult.pass();
                if (readout.status() == Rotor.Status.OVERLAP) {
                    player.sendOverlayMessage(Component.translatable("ic2.wind_meter.info.blocked", readout.distance()));
                    return EventResult.interruptTrue();
                }
                obstructions = readout.obstructions();
                speed = readout.strength();
            } else if (machine.equals(Progression.id("wind_generator")) && level.getBlockEntity(pos) instanceof GeneratorEntity mill) {
                if (level.isClientSide()) return EventResult.interruptTrue();
                if (!Wearables.useInstrument(stack,50,player)) return EventResult.pass();
                obstructions = mill.windObstructions();
                speed = GeneratorEntity.windAt(level,pos) * Math.max(0, 1 - obstructions / 567d);
            } else return EventResult.pass();
            float displayed = roundWind(speed);
            player.sendOverlayMessage(displayed <= 0
                    ? Component.translatable("ic2.wind_meter.info.obstructed", obstructions)
                    : Component.translatable("ic2.wind_meter.info.effective", displayed));
            return EventResult.interruptTrue();
        }
    }

    static EventResult click(Player player,InteractionHand hand,BlockPos pos,Direction face) {
        ItemStack stack=player.getItemInHand(hand);
        if (player.isSpectator() || stack.isEmpty()) return EventResult.pass();
        var tool=BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!tool.getNamespace().equals("ic2")) return EventResult.pass();
        Level level=player.level();
        var state=level.getBlockState(pos);
        if (stack.getItem() instanceof Electric e && e.wind) {
            return e.measure(player, stack, pos, BuiltInRegistries.BLOCK.getKey(state.getBlock()));
        }
        if (tool.getPath().equals("debug_item") && player.isCreative()) {
            if (!level.isClientSide()) {
                var target=level.getBlockEntity(pos);
                var detail=target==null ? state.toString() : target.getClass().getName();
                player.sendOverlayMessage(Component.translatable("ic2.debug.readout",pos.toShortString(),detail));
            }
            return EventResult.interruptTrue();
        }
        if (tool.getPath().equals("meter")) {
            if (player instanceof ServerPlayer server && level.isLoaded(pos)) HandheldContent.measure(server, hand, pos);
            return EventResult.interruptTrue();
        }
        if (face==null || !level.mayInteract(player,pos) || !player.mayUseItemAt(pos,face,stack)) return EventResult.pass();
        if (tool.getPath().equals("upgrade_kit")) {
            var current=BuiltInRegistries.BLOCK.getKey(state.getBlock());
            if (!current.equals(Progression.id("mfe")) && !current.equals(Progression.id("chargepad_mfe"))) return EventResult.pass();
            if (level instanceof ServerLevel server && upgrade(server,pos,state,current.getPath().equals("mfe")?"mfsu":"chargepad_mfsu"))
                stack.consume(1,player);
            return EventResult.interruptTrue();
        }
        if (!tool.getPath().equals("obscurator")) return EventResult.pass();
        return Obscurator.click(player, hand, pos, face, stack);
    }

    private static boolean upgrade(ServerLevel level,BlockPos pos,BlockState old,String target) {
        var tile=level.getBlockEntity(pos);
        if (!(tile instanceof Container inventory)) return false;
        var data=tile.saveWithoutMetadata(level.registryAccess());
        if (data.getBooleanOr("ic2Disabled",false) || data.contains("LootTable")) return false;
        var next=BuiltInRegistries.BLOCK.getOptional(Progression.id(target)).orElseThrow().withPropertiesOf(old);
        var registry=level.registryAccess();
        // Detach the inventory before replacing the block, otherwise vanilla drops a second copy.
        inventory.clearContent();
        boolean replaced=level.setBlock(pos,next,Block.UPDATE_ALL);
        var dest=level.getBlockEntity(pos);
        if (dest==null) {
            level.setBlock(pos,old,Block.UPDATE_ALL);
            dest=level.getBlockEntity(pos);
            replaced=false;
        }
        if (dest==null) throw new IllegalStateException("Cannot restore power unit at "+pos);
        if (replaced && target.equals("mfsu")) data.putString("ic2Unit","MFSU");
        dest.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING,registry,data));
        dest.setChanged();
        return replaced;
    }
    private Instruments() {}
}
