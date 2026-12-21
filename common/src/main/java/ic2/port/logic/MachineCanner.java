package ic2.port.logic;

import ic2.api.transport.FluidPort;
import ic2.port.transport.Reservoir;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * TileEntityCanner has two independent 8 B tanks. The machine exposes only input fill
 * and output drain, even while running. Its own recipes can use the opposite directions.
 * Only the last processing tick commits a complete, freshly validated operation.
 */
public final class MachineCanner implements FluidPort {
    public static final int SOLID = 0, EMPTY = 1, FILL = 2, ENRICH = 3, SWAP = 5;
    public static final int CAPACITY = 8000, BUCKET = 1000;
    private static final String WATER = "minecraft:water";
    private static final Pattern FLUID_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    public record Enrichment(String input, int inputAmount, String additive, int count, String product) {}
    public static final List<Enrichment> ENRICHMENTS = List.of(
            new Enrichment(WATER, BUCKET, "ic2:milk_dust", 1, "ic2:milk"),
            new Enrichment(WATER, BUCKET, "ic2:cf_powder", 1, "ic2:construction_foam"),
            new Enrichment(WATER, BUCKET, "ic2:lapis_dust", 8, "ic2:coolant"),
            new Enrichment("ic2:distilled_water", BUCKET, "ic2:lapis_dust", 1, "ic2:coolant"),
            new Enrichment(WATER, BUCKET, "ic2:bio_chaff", 1, "ic2:biomass"),
            new Enrichment(WATER, 6000, "minecraft:stick", 1, "ic2:hot_water"));

    /** These single, reusable items store an amount on their existing stack. */
    public record Portable(String fluid, int capacity) {}
    public static final Map<String, Portable> PORTABLES = Map.of(
            "ic2:jetpack", new Portable("ic2:biogas", 30000),
            "ic2:cf_pack", new Portable("ic2:construction_foam", 80000),
            "ic2:foam_sprayer", new Portable("ic2:construction_foam", 8000));

    // Never depend on the iteration order of Map.ofEntries across client and dedicated server.
    public static final List<String> FLUIDS = FluidContainers.CELLS.values().stream().distinct().sorted().toList();
    public static int fluidCode(String id) { return id.isEmpty() ? 0 : FLUIDS.indexOf(id) + 1; }
    public static String fluidName(int code) { return code > 0 && code <= FLUIDS.size() ? FLUIDS.get(code-1) : ""; }

    private Reservoir input = new Reservoir(CAPACITY);
    private Reservoir output = new Reservoir(CAPACITY);
    public int inputAmount() { return input.amount(); }
    public String inputId() { return input.fluidId(); }
    public int outputAmount() { return output.amount(); }
    @Override public String fluidId() { return output.fluidId(); }

    public static boolean valid(String id) {
        return id != null && id.length() <= 256 && FLUID_ID.matcher(id).matches();
    }

    @Override public long fill(String id, long amount, boolean simulate) {
        return valid(id) ? input.fill(id, amount, simulate) : 0;
    }

    @Override public long drain(String id, long amount, boolean simulate) {
        return output.drain(id, amount, simulate);
    }

    public void restore(String in, int inAmount, String out, int outAmount) {
        if (inAmount < 0 || inAmount > CAPACITY || outAmount < 0 || outAmount > CAPACITY
                || !(inAmount == 0 ? "".equals(in) : valid(in))
                || !(outAmount == 0 ? "".equals(out) : valid(out)))
            throw new IllegalArgumentException("Invalid saved canner tank");
        input.restore(in, inAmount);
        output.restore(out, outAmount);
    }

    void swap() {
        var old = input;
        input = output;
        output = old;
    }

    /** Input checks are also used for shift-click and by the hopper/upgrade paths. */
    boolean accepts(int mode, int slot, String item) {
        if (slot == 0) {
            if (mode == SOLID) return Recipes.find("canner",SOLID,item) != null;
            if (mode == ENRICH) for (var recipe : ENRICHMENTS) {
                if (recipe.additive.equals(item) && (inputAmount() == 0 || recipe.input.equals(inputId()))) return true;
            }
            return false;
        }
        if (slot != 2) return false;
        if (mode == SOLID) return Recipes.isContainer(item);
        return PORTABLES.containsKey(item)
                || mode != FILL && FluidContainers.CELLS.containsKey(item)
                || mode != EMPTY && (item.equals("minecraft:bucket") || item.equals("ic2:fluid_cell"));
    }

    public static boolean acceptsPortable(int mode, String id, int amount) {
        var portable = PORTABLES.get(id);
        return portable != null && amount >= 0 && amount <= portable.capacity && switch (mode) {
            case EMPTY -> amount > 0;
            case FILL -> amount < portable.capacity;
            case ENRICH -> true;
            default -> false;
        };
    }

    /** A fresh per-tick preview. The callback changes only the two inventory slots. */
    public record Transfer(String fluid, int volume, Runnable apply) {}
    record Operation(int input, int additive, String produced, int output, Transfer container) {}

    /** Fixed-ID inventory used by the pure machine model. In-game slots also know the item components. */
    static Transfer basicTransfer(Machine.Slots slots,int slot,int output,boolean filling,String required,int limit) {
        if (slots.count(slot)==0 || limit<=0) return null;
        String id=slots.item(slot);
        var portable=PORTABLES.get(id);
        if (portable!=null) {
            if (output!=1) return null;
            int level=slots.portableAmount(slot);
            if (slots.count(slot)!=1 || !required.isEmpty() && !portable.fluid.equals(required)
                    || !acceptsPortable(filling?FILL:EMPTY,id,level)) return null;
            int moved=Math.min(limit,filling?portable.capacity-level:level);
            int next=filling?level+moved:level-moved;
            boolean finished=filling ? next==portable.capacity : next==0;
            if (finished && slots.count(output)!=0) return null;
            return new Transfer(portable.fluid,moved,()->slots.updatePortable(slot,next,finished));
        }
        if (limit<BUCKET) return null;
        String fluid=filling?required:FluidContainers.CELLS.get(id);
        if (fluid==null || !required.isEmpty() && !required.equals(fluid)) return null;
        String result=filling ? FluidContainers.fill(id,fluid)
                : id.endsWith("_bucket") ? "minecraft:bucket" : "ic2:fluid_cell";
        if (result.isEmpty() || slots.count(output)>0 && !result.equals(slots.item(output))
                || slots.count(output)>=slots.maxStack(result)) return null;
        return new Transfer(fluid,BUCKET,()-> {
            Machine.consume(slots,slot,1);
            slots.set(output,result,slots.count(output)+1);
        });
    }

    private static Transfer fillContainer(Machine.Slots slots,String fluid,int amount) {
        if (amount<=0 || slots.count(2)==0) return null;
        return slots.prepareContainer(2,1,true,fluid,amount);
    }

    private static Operation emptyContainer(Machine.Slots slots,int slot,Reservoir input,Reservoir output) {
        if (slots.count(slot)==0) return null;
        // The emptying recipe requires the entire content to fit, including a partial cell or large pack.
        var change=slots.prepareContainer(slot,1,false,input.fluidId(),Integer.MAX_VALUE);
        if (change==null || output.fill(change.fluid,change.volume,true)!=change.volume) return null;
        return new Operation(0,0,change.fluid,change.volume,change);
    }

    Operation plan(int mode, Machine.Slots slots) {
        if (mode == EMPTY) return emptyContainer(slots,2,input,output);
        if (inputAmount() == 0) return null;
        if (mode == FILL) {
            var change = fillContainer(slots,inputId(),inputAmount());
            return change == null ? null : new Operation(change.volume,0,"",0,change);
        }
        if (mode == ENRICH) for (var recipe : ENRICHMENTS) {
            if (!recipe.input.equals(inputId()) || inputAmount() < recipe.inputAmount
                    || slots.count(0) < recipe.count || !recipe.additive.equals(slots.item(0))) continue;
            // Fill the optional container first. If its output is blocked, use the tank instead.
            var change = fillContainer(slots,recipe.product,BUCKET);
            int remainder = BUCKET - (change == null ? 0 : change.volume);
            if (output.fill(recipe.product,remainder,true) != remainder) return null;
            return new Operation(recipe.inputAmount,recipe.count,recipe.product,remainder,change);
        }
        return null;
    }

    /** The Fluid Bottler drains its upper slot first. Both operations use the same tank. */
    static boolean bottle(Machine.Slots slots, Reservoir tank, boolean commit) {
        var operation = emptyContainer(slots,0,tank,tank);
        if (operation == null) {
            var change = fillContainer(slots,tank.fluidId(),tank.amount());
            if (change == null) return false;
            operation = new Operation(change.volume,0,"",0,change);
        }
        if (commit) complete(slots,operation,tank,tank);
        return true;
    }

    void complete(Machine.Slots slots, Operation operation) {
        complete(slots,operation,input,output);
    }

    private static void complete(Machine.Slots slots, Operation operation, Reservoir input, Reservoir output) {
        if (operation.container != null) operation.container.apply.run();
        if (operation.additive != 0) Machine.consume(slots,0,operation.additive);
        if (operation.input != 0) input.drain(input.fluidId(),operation.input,false);
        if (operation.output != 0) output.fill(operation.produced,operation.output,false);
    }
}
