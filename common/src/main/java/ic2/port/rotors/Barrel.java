package ic2.port.rotors;

import java.util.function.BooleanSupplier;
import java.util.random.RandomGenerator;

/** TileEntityBarrel's quantities are litres (one mug each). A carried barrel retains recipe ratios,
 * not its unfermented ingredients. The compact value also selects the exact ItemBooze variant. */
public final class Barrel {
    static final int BEER=1, RUM=2, CAPACITY=32;
    public static final String[] DRINKS = {"beer_brew", "beer_youngster", "beer_beer", "beer_ale", "beer_dragon_blood",
            "beer_black_stuff", "rum"};
    public record Mug(int beverage, int body, int alcohol, int progress) {}
    int type, amount, age, wheat, hops, body, alcohol, stage;
    boolean opened;

    public static int rumTime(int amount) { return (int)(1200 * amount * Math.pow(.95, amount - 1)); }
    public static int duration(int stage) { return (int)(24000 * Math.pow(3, stage == 4 ? 6 : stage)); }

    public void tick() {
        if (amount <= 0) return;
        if (age < Integer.MAX_VALUE) age++;
        if (type == BEER && stage < 5 && age >= duration(stage)) { stage++; age = 0; }
    }

    public int add(String item, int count, RandomGenerator random) {
        return add(item,count,random::nextBoolean);
    }

    int waterRoom() { return opened || type==RUM ? 0 : CAPACITY-amount; }

    void water(int litres) {
        if (litres<=0 || litres>waterRoom()) throw new IllegalArgumentException("Barrel capacity");
        type=BEER;
        amount+=litres;
    }

    int add(String item, int count, BooleanSupplier coin) {
        if (opened || count <= 0) return 0;
        if (item.equals("minecraft:sugar_cane")) {
            if (type == BEER || age > 600) return 0;
            type = RUM;
            int used = Math.min(count, CAPACITY-amount);
            amount += used;
            return used;
        }
        if (type == RUM) return 0;
        if (item.equals("minecraft:water_bucket") || item.equals("ic2:water_cell")) {
            if (waterRoom()==0) return 0;
            water(1);
            return 1;
        }
        int used;
        if (item.equals("minecraft:wheat")) { used = Math.min(count, 64 - wheat); wheat += used; }
        else if (item.equals("ic2:hops")) { used = Math.min(count, 64 - hops); hops += used; }
        else return 0;
        if (used == 0) return 0;
        type = BEER;
        if (stage == 0) age = 0;
        else if (stage == 1) {
            if (coin.getAsBoolean()) stage = 0;
            else if (coin.getAsBoolean()) stage = 5;
        } else if (stage > 2 || coin.getAsBoolean()) stage = 5;
        return used;
    }

    private void open() {
        if (opened) return;
        if (type == BEER) {
            float h = hops == 0 ? 0 : (float) hops / wheat;
            alcohol = h <= .25f ? 0 : h <= 1f/3 ? 1 : h <= .5f ? 2 : h < 2 ? 3 : (int)Math.min(6, Math.floor(h) + 2);
            float s = (float)(hops + wheat) / amount;
            body = s <= 5f/12 ? 0 : s <= .5f ? 1 : s < 1 ? 2 : s == 1 ? 3 : s < 2 ? 4 : s < 2.4f ? 5 : 6;
            if (h >= 5 || s >= 4) stage = 5;
        }
        opened = true;
    }

    private long rumPercent() { return (long)age*100/rumTime(amount); }
    int progress() { return type==RUM && amount>0 ? (int)Math.min(100,rumPercent()) : 0; }

    int pack() {
        if (amount<=0) return 0;
        open();
        int recipe=type==RUM ? progress() : body | alcohol<<3 | stage<<6;
        return type | (amount-1)<<2 | recipe<<7;
    }

    /** Reject unsupported recipes instead of recovering liquid from arbitrary item data. */
    static Barrel unpack(int value) {
        Barrel b=new Barrel();
        if (value==0) return b;
        if ((value & ~0xffff)!=0) return null;
        b.type=value&3;
        b.amount=((value>>>2)&31)+1;
        if (b.type==BEER) {
            b.body=(value>>>7)&7;
            b.alcohol=(value>>>10)&7;
            b.stage=value>>>13;
            if (b.body>6 || b.alcohol>6 || b.stage>5) return null;
            b.opened=true;
        } else if (b.type==RUM) {
            int percent=value>>>7;
            if (percent>100) return null;
            b.age=rumTime(b.amount)*percent/100;
        } else return null;
        return b;
    }

    public Mug pour() {
        if (amount==0) return null;
        open();
        var mug = new Mug(type==RUM ? 6 : stage, body, alcohol, progress());
        // 1.12.2 uses integer division before recomputing the remaining rum's age.
        if (type==RUM) age=(int)Math.min(Integer.MAX_VALUE,rumPercent()/100*rumTime(amount-1));
        if (--amount==0) {
            type=wheat=hops=body=alcohol=stage=0;
            opened=false;
        }
        return mug;
    }

    boolean valid() {
        if (age<0 || amount<0 || amount>CAPACITY) return false;
        if (type==RUM) return amount>0 && wheat==0 && hops==0 && body==0 && alcohol==0 && stage==0;
        if (type==BEER) return wheat>=0 && wheat<=64 && hops>=0 && hops<=64 && body>=0 && body<=6
                && alcohol>=0 && alcohol<=6 && stage>=0 && stage<=5 && (!opened || amount>0);
        return type==0 && amount==0 && !opened && wheat==0 && hops==0 && body==0 && alcohol==0 && stage==0;
    }
}
