package ic2.port.transport;

import ic2.api.transport.FluidPort;

/** Single-fluid tank with a fixed capacity. A pipe may transfer its capacity once per second. */
public final class Reservoir implements FluidPort {
    public final int capacity;
    private String fluid = "";
    private int amount;
    public Reservoir(int capacity) {
        if(capacity <= 0) throw new IllegalArgumentException("Tank capacity");
        this.capacity = capacity;
    }
    public int amount() { return amount; }
    @Override public String fluidId() { return fluid; }
    @Override public long fill(String id,long requested,boolean simulate) {
        if (requested <= 0 || id == null || id.isEmpty() || (amount > 0 && !fluid.equals(id))) return 0;
        int moved = (int)Math.min(requested,capacity-amount);
        if (!simulate && moved > 0) {
            amount += moved;
            fluid = id;
        }
        return moved;
    }
    @Override public long drain(String id,long requested,boolean simulate) {
        if (requested <= 0 || !fluid.equals(id)) return 0;
        int moved = (int)Math.min(requested,amount);
        if (!simulate) {
            amount -= moved;
            if (amount == 0) fluid = "";
        }
        return moved;
    }
    public void restore(String id, int quantity) {
        if (quantity < 0 || quantity > capacity || quantity > 0 && id.isBlank())
            throw new IllegalArgumentException("Invalid saved tank content");
        amount = quantity;
        fluid = amount == 0 ? "" : id;
    }
    /** An output reserves its receiver before changing this tank. */
    @FunctionalInterface public interface Outlet {
        int move(int maximum, boolean simulate);
    }
    public Outlet outlet(FluidPort target) {
        return (maximum,simulate) -> {
            if (maximum <= 0 || amount == 0 || target == this) return 0;
            if (!simulate) return transfer(this,target,maximum);
            int offered = Math.min(amount,maximum);
            long accepted = target.fill(fluid,offered,true);
            return accepted > 0 && accepted <= offered ? (int) accepted : 0;
        };
    }

    public static int transfer(FluidPort source,FluidPort target,int max) {
        String fluid = source.fluidId();
        if (source == target || max <= 0 || fluid.isEmpty()) return 0;
        long available = source.drain(fluid,max,true);
        long accepted = target.fill(fluid,available,true);
        if (accepted <= 0 || accepted > available || available > max) return 0;
        long drained = source.drain(fluid,accepted,false);
        long inserted = target.fill(fluid,drained,false);
        if (drained > inserted && source.fill(fluid,drained-inserted,false) != drained-inserted)
            throw new IllegalStateException("Fluid endpoint violated simulation contract");
        return Math.toIntExact(inserted);
    }
}
