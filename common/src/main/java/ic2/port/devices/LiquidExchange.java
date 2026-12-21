package ic2.port.devices;

import ic2.api.transport.FluidPort;
import ic2.port.logic.FluidContainers;
import ic2.port.transport.Reservoir;
import java.util.Map;

import static ic2.port.reactor.CoolantCircuit.COLD;
import static ic2.port.reactor.CoolantCircuit.HOT;

/** The two cooling recipes, each with a 2 B input and a 2 B output. No liquid is voided on overflow. */
public final class LiquidExchange implements FluidPort {
    public static final String LAVA = "minecraft:lava", PAHOEHOE = "ic2:pahoehoe_lava";
    public static final int CAPACITY = 2000, CONDUCTOR_HU = 10, CONDUCTORS = 10;
    public static final Map<String,String> PRODUCTS = Map.of(HOT,COLD,LAVA,PAHOEHOE);
    private final Reservoir hot = new Reservoir(CAPACITY);
    private final Reservoir cold = new Reservoir(CAPACITY);
    private int heat;
    private long tick = Long.MIN_VALUE;
    private int drawn,previous;

    public record Container(String item,String fluid) {}
    public static Container empty(String id) {
        String fluid = FluidContainers.CELLS.get(id);
        if (fluid == null || !PRODUCTS.containsKey(fluid)) return null;
        return new Container(id.endsWith("_bucket") ? "minecraft:bucket" : "ic2:fluid_cell",fluid);
    }
    public static Container fillContainer(String id,String fluid) {
        if (!PRODUCTS.containsValue(fluid)) return null;
        String filled = FluidContainers.fill(id,fluid);
        return filled.isEmpty() ? null : new Container(filled,fluid);
    }

    public int heat() { return heat; }
    public String inputId() { return hot.fluidId(); }
    public int input() { return hot.amount(); }
    public int output() { return cold.amount(); }
    @Override public String fluidId() { return cold.fluidId(); }
    @Override public long fill(String id,long amount,boolean simulate) {
        return id != null && PRODUCTS.containsKey(id) ? hot.fill(id,amount,simulate) : 0;
    }
    @Override public long drain(String id,long amount,boolean simulate) {
        return cold.drain(id,amount,simulate);
    }

    /** HU and liquid conversion are integral. Respect destination space as well as available conductors. */
    public int exchange(int maximum,int huPerMb) {
        if (huPerMb <= 0 || maximum<=heat || hot.amount()==0) return 0;
        String result = PRODUCTS.get(hot.fluidId());
        int limit = Math.min(maximum,CONDUCTOR_HU*CONDUCTORS);
        int possible = Math.min(hot.amount(),(limit-heat)/huPerMb);
        int moved = (int)cold.fill(result,possible,true);
        if (moved <= 0) return 0;
        hot.drain(hot.fluidId(),moved,false);
        cold.fill(result,moved,false);
        heat += moved*huPerMb;
        return moved;
    }

    private void advance(long now) {
        if (tick == now) return;
        previous = tick + 1 == now ? drawn : 0;
        drawn = 0;
        tick = now;
    }
    public int draw(int request,int maximum,long now) {
        advance(now);
        int moved = Math.min(heat,Math.min(request,maximum-drawn));
        if (moved<=0) return 0;
        heat -= moved;
        drawn += moved;
        return moved;
    }
    public int previous(long now) {
        advance(now);
        return previous;
    }
    public void restore(String inputId,int input,String outputId,int output,int hu) {
        hot.restore(PRODUCTS.containsKey(inputId) ? inputId : "",PRODUCTS.containsKey(inputId) ? Math.clamp(input,0,CAPACITY) : 0);
        cold.restore(PRODUCTS.containsValue(outputId) ? outputId : "",PRODUCTS.containsValue(outputId) ? Math.clamp(output,0,CAPACITY) : 0);
        heat = Math.clamp(hu,0,CONDUCTOR_HU*CONDUCTORS);
        drawn = previous = 0;
        tick = Long.MIN_VALUE;
    }
}
