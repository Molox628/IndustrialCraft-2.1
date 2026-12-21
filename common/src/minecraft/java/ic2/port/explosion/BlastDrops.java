package ic2.port.explosion;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gamerules.GameRules;

/** Merge only equal item components. Do not mix charged tools or lose contents of portable storage. */
final class BlastDrops implements BiConsumer<ItemStack,BlockPos> {
    private record Key(int x,int z,ItemStack item) {
        @Override public int hashCode() { return (x*31+z)*31+ItemStack.hashItemAndComponents(item); }
        @Override public boolean equals(Object other) {
            return other instanceof Key k && k.x==x && k.z==z && ItemStack.isSameItemSameComponents(k.item,item);
        }
    }
    private static final class Batch { long count; int height=Integer.MIN_VALUE; }
    private final Map<Key,Batch> drops = new LinkedHashMap<>();
    private final ServerLevel level;
    private final float rate;
    boolean consumed;
    BlastDrops(ServerLevel level,float rate) {
        this.level=level;
        this.rate=level.getGameRules().get(GameRules.BLOCK_DROPS) ? rate : 0;
    }
    @Override public void accept(ItemStack item,BlockPos pos) {
        if(consumed || item.isEmpty() || !(rate>0) || level.getRandom().nextFloat()>rate) return;
        var key=new Key(pos.getX()/2,pos.getZ()/2,item.copyWithCount(1));
        var batch=drops.computeIfAbsent(key,k->new Batch());
        batch.count+=item.getCount();
        batch.height=Math.max(batch.height,pos.getY());
    }
    void spawn() {
        drops.forEach((key,batch)->{
            while(batch.count>0) {
                int amount=(int)Math.min(batch.count,Math.clamp(key.item.getMaxStackSize(),1,64));
                var item=new ItemEntity(level,(key.x+(double)level.getRandom().nextFloat())*2,batch.height+.5,
                        (key.z+(double)level.getRandom().nextFloat())*2,key.item.copyWithCount(amount));
                item.setDefaultPickUpDelay();
                level.addFreshEntity(item);
                batch.count-=amount;
            }
        });
        drops.clear();
    }
}
