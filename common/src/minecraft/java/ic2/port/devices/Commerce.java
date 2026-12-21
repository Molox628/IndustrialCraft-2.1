package ic2.port.devices;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import static ic2.port.devices.DeviceLayout.*;

/** Both the GUI and the hand purchase use the same checked transaction on the server thread. */
final class Commerce {
    private final DeviceEntity tile;
    private final boolean energy;
    private ItemStack lastOffer=ItemStack.EMPTY;
    private boolean busy;
    int stock, count;
    boolean infinite;

    Commerce(DeviceEntity tile) {
        this.tile=tile;
        energy=tile.name.equals(ENERGY);
    }

    static boolean admin(Player player) {
        return player instanceof ServerPlayer server
                && server.level().getServer().getPlayerList().isOp(server.nameAndId());
    }

    private record Location(Container inventory,int slot) {}
    private record Cell(Location key,ItemStack before,SalePlan.Space space) {
        ItemStack item() { return key.inventory.getItem(key.slot); }
        boolean apply(SalePlan.Move move,ItemStack cost) {
            Container inventory=key.inventory;
            if (!ItemStack.matches(before,item())) return false;
            int count=before.getCount()-move.take();
            if (move.take()>0) {
                var extracted=inventory.removeItem(key.slot,move.take());
                if (!ItemStack.matches(extracted,before.copyWithCount(move.take()))
                        || !ItemStack.matches(item(),before.copyWithCount(count))) return false;
            }
            if (move.put()>0) {
                var next=cost.copyWithCount(count+move.put());
                inventory.setItem(key.slot,next.copy());
                if (!ItemStack.matches(next,item())) return false;
            }
            return true;
        }
        void restore() {
            key.inventory.setItem(key.slot,before.copy());
            key.inventory.setChanged();
        }
    }

    private static boolean valid(ItemStack item) {
        return !item.isEmpty() && item.getCount()<=Math.min(64,item.getMaxStackSize());
    }

    private void inspect(Container container,int index,Direction face,boolean privileged,ItemStack goods,ItemStack payment,
                         List<Cell> slots,Set<Location> seen) {
        if (index<0 || index>=container.getContainerSize()) return;
        Location key=new Location(container,index);
        if (!seen.add(key)) return;
        var stored=container.getItem(index);
        var sided=!privileged && container instanceof WorldlyContainer accessible ? accessible : null;
        int stock=0,room=0;
        if (!goods.isEmpty() && ItemStack.isSameItemSameComponents(goods,stored)
                && container.canTakeItem(tile,index,stored)
                && (sided==null || sided.canTakeItemThroughFace(index,stored,face))) stock=stored.getCount();
        if (!payment.isEmpty() && (stored.isEmpty() || ItemStack.isSameItemSameComponents(payment,stored))
                && container.canPlaceItem(index,payment)
                && (sided==null || sided.canPlaceItemThroughFace(index,payment,face)))
            room=Math.max(0,Math.min(64,Math.min(payment.getMaxStackSize(),container.getMaxStackSize(payment)))-stored.getCount());
        if (room>0 || stock>0) slots.add(new Cell(key,stored.copy(),new SalePlan.Space(stock,room)));
    }

    private void collect(Container inventory,Direction face,boolean privileged,ItemStack goods,ItemStack payment,
                         List<Cell> slots,Set<Location> seen) {
        if (!privileged && inventory instanceof WorldlyContainer sided) {
            for (int i : sided.getSlotsForFace(face)) inspect(inventory,i,face,false,goods,payment,slots,seen);
        } else {
            for (int i=0; i<inventory.getContainerSize(); i++)
                inspect(inventory,i,face,privileged,goods,payment,slots,seen);
        }
    }

    /** Keep both physical inventories in the reservation so the same stack cannot be counted twice. */
    private static ChestBlockEntity secondHalf(Level level,Container inventory) {
        if (!(inventory instanceof ChestBlockEntity chest)) return null;
        var state=chest.getBlockState();
        if (!(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE)==ChestType.SINGLE) return null;
        var pos=ChestBlock.getConnectedBlockPos(chest.getBlockPos(),state);
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof ChestBlockEntity other)) return null;
        var next=other.getBlockState();
        return next.is(state.getBlock()) && next.getValue(ChestBlock.TYPE)==state.getValue(ChestBlock.TYPE).getOpposite()
                && next.getValue(ChestBlock.FACING)==state.getValue(ChestBlock.FACING)
                && ChestBlock.getConnectedBlockPos(pos,next).equals(chest.getBlockPos()) ? other : null;
    }

    private record Neighbor(Container inventory,Direction face,boolean personal,boolean privileged) {}

    private List<Cell> storage(ItemStack goods,ItemStack payment) {
        var slots=new ArrayList<Cell>();
        var seen=new HashSet<Location>();
        var level=tile.getLevel();
        var neighbors=new ArrayList<Neighbor>(6);
        for (Direction side : Direction.values()) {
            var pos=tile.getBlockPos().relative(side);
            if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof Container adjacent) || adjacent==tile) continue;
            boolean safe=false,personal=false;
            if (adjacent instanceof DeviceEntity other) {
                safe=other.name.equals(CHEST);
                if (safe && !other.canSupply(tile)) continue;
                personal=safe || other.shop!=null;
            }
            neighbors.add(new Neighbor(adjacent,side.getOpposite(),personal,safe));
        }
        // StackUtil visits personal inventories first. Within each one it tops up existing
        // stacks before opening an empty slot, even when storing into a double chest.
        neighbors.sort(java.util.Comparator.comparing(Neighbor::personal).reversed()
                .thenComparingInt(n -> n.face.ordinal()));
        for (var neighbor : neighbors) {
            int start=slots.size();
            var first=neighbor.inventory;
            Container second=secondHalf(level,first);
            if (second instanceof ChestBlockEntity half && first instanceof ChestBlockEntity chest
                    && half.getBlockPos().compareTo(chest.getBlockPos())<0) {
                first=half;
                second=chest;
            }
            collect(first,neighbor.face,neighbor.privileged,goods,payment,slots,seen);
            if (second!=null) collect(second,neighbor.face,false,goods,payment,slots,seen);
            if (!payment.isEmpty())
                slots.subList(start,slots.size()).sort(java.util.Comparator.comparing(c -> c.before.isEmpty()));
        }
        return slots;
    }

    void updateStock() {
        if (energy) return;
        var goods=tile.getItem(1);
        lastOffer=goods.copy();
        stock=infinite ? -1 : !valid(goods) ? 0 : SalePlan.available(
                storage(goods,ItemStack.EMPTY).stream().map(Cell::space).toList(),goods.getCount());
    }

    private boolean reserveAndTransfer(ItemStack payment,ItemStack goods) {
        List<Cell> slots=storage(goods,payment);
        var plan=SalePlan.reserve(slots.stream().map(Cell::space).toList(),payment.getCount(),goods.getCount());
        if (plan==null) return false;
        var changed=new ArrayList<Cell>();
        for (var move : plan.moves()) {
            var cell=slots.get(move.index());
            changed.add(cell);
            if (!cell.apply(move,payment)) {
                for (var revert : changed.reversed()) revert.restore();
                return false;
            }
        }
        for (var cell : changed) cell.key.inventory.setChanged();
        return true;
    }

    boolean matches(ItemStack stack) {
        var price=tile.getItem(0);
        return valid(price) && ItemStack.isSameItemSameComponents(price,stack) && stack.getCount()>=price.getCount();
    }

    /** A full output, incompatible components or one missing item abort the entire sale. */
    private boolean transact(ItemStack paid,Player player) {
        if (busy || !matches(paid)) return false;
        ItemStack cost=tile.getItem(0).copy();
        ItemStack goods=energy ? ItemStack.EMPTY : tile.getItem(1).copy();
        if (energy) {
            if (!SalePlan.canCredit(tile.credit,tile.offer)) return false;
        } else if (!valid(goods) || player==null && !tile.canDeliver(goods)) return false;
        busy=true;
        try {
            if ((energy || !infinite) && !reserveAndTransfer(cost,goods)) return false;
            if (player==null) tile.removeItem(energy ? 1 : 2,cost.getCount());
            else paid.shrink(cost.getCount());
            if (energy) tile.credit+=tile.offer;
            else {
                if (player==null) tile.deliver(goods);
                else player.getInventory().placeItemBackInInventory(goods,net.minecraft.util.Prediction.SERVER_ONLY);
                if (count<Integer.MAX_VALUE) count++;
                updateStock();
            }
            if (player!=null) player.getInventory().setChanged();
            tile.setChanged();
            ic2.port.audio.AudioContent.play(tile.getLevel(),tile.getBlockPos(),"Machines/o-mat.ogg");
            return true;
        } finally {
            busy=false;
        }
    }

    void tick(Level level) {
        if (!energy && ((level.getGameTime()+tile.getBlockPos().asLong())%64==0
                || !ItemStack.matches(lastOffer,tile.getItem(1)))) updateStock();
        var payment=tile.getItem(energy ? 1 : 2);
        if (!payment.isEmpty()) transact(payment,null);
    }
    void buy(Player player) {
        var level=tile.getLevel();
        if (level==null || level.isClientSide() || !player.isAlive() || player.isSpectator() || tile.isRemoved()
                || level.getBlockEntity(tile.getBlockPos())!=tile || player.level()!=level
                || !player.isWithinBlockInteractionRange(tile.getBlockPos(),0.0)) return;
        if (!transact(player.getMainHandItem(),player))
            player.sendOverlayMessage(Component.translatable("gui.ic2.out_of_stock"));
    }

    String panel(Player player) {
        if (tile.permits(player)) return !energy && admin(player) ? TRADE_ADMIN : tile.name;
        return energy ? ENERGY_BUY : TRADE_BUY;
    }
    boolean event(Player player,int button) {
        if (!tile.permits(player)) return false;
        if (energy) {
            if (button<0 || button>7) return false;
            tile.offer=SalePlan.offer(tile.offer,button);
        } else {
            if (button!=0 || !admin(player)) return false;
            infinite=!infinite;
            updateStock();
        }
        tile.setChanged();
        return true;
    }
}
