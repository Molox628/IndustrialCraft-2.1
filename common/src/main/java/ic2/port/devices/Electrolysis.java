package ic2.port.devices;

import ic2.api.transport.FluidPort;
import ic2.port.transport.Reservoir;

/** TileEntityElectrolyzer splits 40 mB of water into the lower and upper tanks every 200 powered ticks. */
public final class Electrolysis {
    public static final int DURATION=200, COST=32, WATER=40, HYDROGEN=26, OXYGEN=13;
    public static final String INPUT="minecraft:water", DOWN="ic2:hydrogen", UP="ic2:oxygen";
    public record Cycle(int energy,int progress,boolean active) {}

    public static Cycle advance(int energy,int progress,Reservoir input,FluidPort down,FluidPort up) {
        if (energy < COST || input.drain(INPUT,WATER,true)!=WATER || down == null || up == null || down == up
                || down.fill(DOWN,HYDROGEN,true)!=HYDROGEN || up.fill(UP,OXYGEN,true)!=OXYGEN)
            return new Cycle(energy,0,false);
        if (progress+1<DURATION) return new Cycle(energy-COST,progress+1,true);

        // Both destinations must accept their entire batch. Reverse partial commits before charging.
        long lower = down.fill(DOWN,HYDROGEN,false);
        if (lower != HYDROGEN) {
            undo(down,DOWN,lower);
            return new Cycle(energy,0,false);
        }
        long upper = up.fill(UP,OXYGEN,false);
        if (upper != OXYGEN) {
            undo(up,UP,upper);
            undo(down,DOWN,lower);
            return new Cycle(energy,0,false);
        }
        input.drain(INPUT,WATER,false);
        return new Cycle(energy-COST,0,true);
    }

    private static void undo(FluidPort tank,String fluid,long amount) {
        if (amount > 0 && tank.drain(fluid,amount,false)!=amount)
            throw new IllegalStateException("Electrolyzer tank lost its reservation");
    }
    private Electrolysis() {}
}
