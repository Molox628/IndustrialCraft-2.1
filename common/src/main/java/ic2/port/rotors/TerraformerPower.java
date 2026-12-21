package ic2.port.rotors;

/** The EU grid supplies whole units. Carry forward the unused fraction of the last paid EU
 * for add-on blueprints with fractional consumption. Effective precision: 1 micro-EU per attempt. */
final class TerraformerPower {
    static final int CAPACITY=100000;
    private static final int UNIT=10_000_000;
    private long balance;

    static long price(double eu) {
        if (!Double.isFinite(eu) || eu<0 || eu>CAPACITY) return -1;
        return (long)Math.ceil(eu*1_000_000)*10;
    }

    int whole() { return (int)(balance/UNIT); }
    int credit() { return (int)(balance%UNIT); }
    int demand() { return CAPACITY-whole(); }
    boolean ready(long price) { return price>=0 && balance>=price; }
    void use(long price,boolean success) {
        if (!ready(price)) throw new IllegalArgumentException("Unpaid terraform operation");
        balance-=success ? price : price/10;
    }
    void add(int eu) {
        if (eu<0 || eu>demand()) throw new IllegalArgumentException("EU outside the advertised demand");
        balance+=(long)eu*UNIT;
    }
    void restore(int eu,int credit) {
        balance=(long)Math.clamp(eu,0,CAPACITY)*UNIT+(credit>=0 && credit<UNIT ? credit : 0);
    }
}
