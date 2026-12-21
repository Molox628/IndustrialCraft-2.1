package ic2.port.rotors;

import java.util.function.BooleanSupplier;
import java.util.function.LongPredicate;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;

/** One external water container, checked in a private slot. The server hand is not touched during simulation. */
public abstract class BarrelWater {
    private static BarrelWater platform;
    private final long litre;

    protected BarrelWater(long unitsPerBucket) {
        if (unitsPerBucket<=0 || unitsPerBucket>Long.MAX_VALUE/Barrel.CAPACITY) throw new IllegalArgumentException();
        litre=unitsPerBucket;
    }

    public static void register(BarrelWater backend) { platform=backend; }

    /** Raw transfer units. Negative means water with components, which this tank cannot store. */
    protected abstract long water(SimpleContainer item);

    /** Execute in an outer transaction. Commit only when the predicate approves the tentative result. */
    protected abstract long draw(SimpleContainer item,long maximum,LongPredicate approve);

    static boolean contains(ItemStack held) {
        return platform!=null && !held.isEmpty() && held.getCount()<=held.getMaxStackSize()
                && platform.water(new SimpleContainer(held.copyWithCount(1)))!=0;
    }

    record Serving(ItemStack returned,int litres) {}

    static Serving take(ItemStack held,int room,boolean creative,BooleanSupplier ready) {
        if (platform==null || held.isEmpty() || held.getCount()>held.getMaxStackSize() || room<=0) return null;
        return platform.extract(held.copyWithCount(1),room,creative,ready);
    }

    private Serving extract(ItemStack initial,int room,boolean creative,BooleanSupplier ready) {
        long before=water(new SimpleContainer(initial.copy()));
        long litres=Math.min(room,before/litre);
        // A handler may throttle a 3 L request to, say, 1.4 L. Roll it back, then try exactly 1 L.
        for (int attempt=0;attempt<2 && litres>0;attempt++) {
            var slot=new SimpleContainer(initial.copy());
            long maximum=litres*litre;
            var accepted=new Serving[1];
            long moved=draw(slot,maximum,actual->{
                if (actual<litre || actual>maximum || actual%litre!=0) return false;
                var result=slot.getItem(0);
                if (result.getCount()!=1 || ItemStack.matches(result,initial)) return false;
                long remaining=water(new SimpleContainer(result.copy()));
                if (remaining!=before-actual || !ready.getAsBoolean()) return false;
                accepted[0]=new Serving(result.copy(),(int)(actual/litre));
                return !creative;
            });
            if (accepted[0]!=null) return accepted[0];
            if (moved<=0 || moved>maximum || moved%litre==0) break;
            litres=moved/litre;
        }
        return null;
    }
}
