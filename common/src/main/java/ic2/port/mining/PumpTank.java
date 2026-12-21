package ic2.port.mining;

/** Single-fluid tank. External consumers can simulate extraction without reserving any liquid. */
public final class PumpTank {
    public static final int CAPACITY = 8000;
    private String fluid = "";
    private int amount;

    public String fluid() { return fluid; }
    public int amount() { return amount; }
    public int room(String id) {
        if (id == null || id.isEmpty() || amount != 0 && !fluid.equals(id)) return 0;
        return CAPACITY - amount;
    }
    public void restore(String id, int amount) {
        if (amount < 0 || amount > CAPACITY || (amount == 0) != id.isEmpty()
                || amount != 0 && !id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
            throw new IllegalArgumentException("Invalid pump tank");
        this.fluid = id;
        this.amount = amount;
    }
    public void add(String id, int mb) {
        if (mb <= 0 || mb > room(id)) throw new IllegalArgumentException("Incompatible or excess pump fluid");
        fluid = id;
        amount += mb;
    }
    public int drain(String id, long mb, boolean simulation) {
        if (mb <= 0 || !fluid.equals(id)) return 0;
        int transferred = (int)Math.min(amount, mb);
        if (!simulation) {
            amount -= transferred;
            if (amount == 0) fluid = "";
        }
        return transferred;
    }
}
