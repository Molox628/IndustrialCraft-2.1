package ic2.port;

import ic2.api.transport.FluidPort;
import ic2.port.logic.Machine;
import ic2.port.logic.MachineCanner;
import ic2.port.transport.FluidSlots;
import ic2.port.transport.Reservoir;
import ic2.port.transport.TransportContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

/** Shared, component-preserving inventory operations for the canners and bottling plant. */
public interface MachineContainers extends Machine.Slots, Container {
    /** ItemFilledFuelCan emits two furnace ticks per charge unit. */
    static int filledCanTime(ItemStack stack) {
        if (stack.getCount()!=1 || !BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(Identifier.parse("ic2:filled_fuel_can"))) return 0;
        int value=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getIntOr("value",0);
        return value>=2 && value<=8000 ? value*2 : 0;
    }

    static int portableAmount(String id, ItemStack stack) {
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        if (!id.equals("ic2:foam_sprayer")) return tag.getIntOr("ic2Tank",0);
        // Older sprayers stored only whole applications of 100 mB.
        int shots = tag.getIntOr("ic2Foam",0);
        int rest = tag.getIntOr("ic2FoamRemainder",0);
        return shots < 0 || shots > 80 || rest < 0 || rest >= 100 ? -1 : shots*100+rest;
    }

    @Override default MachineCanner.Transfer prepareContainer(int slot, int output, boolean filling, String required, int limit) {
        if (!filling) {
            String actual = FluidSlots.contents(getItem(slot));
            if (!required.isEmpty() && !required.equals(actual)) return null;
            required = actual;
        }
        return FluidSlots.prepare(this,slot,output,filling,required,limit);
    }

    @Override default int portableAmount(int slot) { return portableAmount(item(slot),getItem(slot)); }

    static ItemStack withPortableAmount(ItemStack stack, int amount) {
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        var portable = MachineCanner.PORTABLES.get(id);
        if (portable == null || amount < 0 || amount > portable.capacity()
                || stack.getCount() != 1)
            throw new IllegalStateException("Invalid portable tank change");
        var changed = stack.copy();
        CustomData.update(DataComponents.CUSTOM_DATA,changed,tag -> {
            if (id.equals("ic2:foam_sprayer")) {
                tag.putInt("ic2Foam",amount/100);
                tag.putInt("ic2FoamRemainder",amount%100);
            } else tag.putInt("ic2Tank",amount);
        });
        return changed;
    }

    @Override default void updatePortable(int slot, int amount, boolean toOutput) {
        if (toOutput && count(1) != 0) throw new IllegalStateException("Blocked canner output");
        var changed = withPortableAmount(getItem(slot),amount);
        if (toOutput) removeItem(slot,1);
        setItem(toOutput ? 1 : slot,changed);
    }
    @Override default boolean inTag(String item,String tag) {
        var key = Identifier.tryParse(tag);
        return key != null && getItem(0).is(TagKey.create(Registries.ITEM,key));
    }

    @Override default int count(int slot) { return getItem(slot).getCount(); }
    @Override default void set(int slot, String id, int count) {
        // A tag match must never replace a partly consumed third-party stack with its IC2 equivalent.
        if (count > 0 && count < count(slot) && id.equals(item(slot))) {
            removeItem(slot, count(slot)-count);
            return;
        }
        setItem(slot, count == 0 ? ItemStack.EMPTY :
                new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).orElseThrow(), count));
    }

    @Override default int maxStack(String id) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.parse(id))
                .map(item -> item.getDefaultInstance().getMaxStackSize()).orElse(0);
    }

    static void fluidUpgrade(Level level, BlockPos pos, FluidPort machine, ItemStack upgrade) {
        if (upgrade.isEmpty()) return;
        String id = BuiltInRegistries.ITEM.getKey(upgrade.getItem()).toString();
        boolean pulling = id.equals("ic2:fluid_pulling_upgrade");
        if (!pulling && !id.equals("ic2:fluid_ejector_upgrade")) return;
        int amount = 50 << (2 * Math.min(4,upgrade.getCount()-1));
        for (var side : Direction.values()) {
            if (!ic2.port.transport.Upgrades.allows(upgrade,side)) continue;
            var target = pos.relative(side);
            if (!level.isLoaded(target)) continue;
            if (!(level.getBlockEntity(target) instanceof FluidPort port)) {
                ic2.port.transport.ExternalTank.transfer(machine,side,pulling,amount,false);
                continue;
            }
            if (!TransportContent.open(port,side.getOpposite())) continue;
            if (!pulling) Reservoir.transfer(machine,port,amount);
            else if (TransportContent.canDrain(port, side.getOpposite())) Reservoir.transfer(port,machine,amount);
        }
    }
}
