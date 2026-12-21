package ic2.port.transport;

import static ic2.port.logic.FluidContainers.CELLS;
import ic2.api.energy.TeleporterStorage;
import ic2.api.transport.FluidPort;
import ic2.port.EnergyNetwork;
import ic2.port.audio.AudioContent;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import ic2.port.IndustrialInventory;
import ic2.port.config.ExperimentalConfig;
import ic2.port.transport.TransportContent.Pipe;
import ic2.port.transport.TransportContent.Storage;
import java.util.*;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.NonNullList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

final class TransportEntity extends IndustrialInventory implements FluidPort, NativeTank.Owner {
    final String name;
    private final Reservoir reservoir;
    final NativeTank nativeTank;
    private final boolean pipe, buffer, storage;
    private BlockPos target;
    private int cooldown;
    private boolean leftNext = true;
    // An absent mask is the original all-open behaviour. Rendered arms alone are not authoritative.
    private int blockedFaces;
    private boolean refreshPipe;
    private int recheckConnections;
    private int coverMask;

    boolean open(Direction side) { return (blockedFaces & (1 << side.get3DDataValue())) == 0; }
    void setBlocked(Direction side, boolean blocked) {
        int bit = 1 << side.get3DDataValue();
        blockedFaces = blocked ? blockedFaces | bit : blockedFaces & ~bit;
        setChanged();
    }
    TransportEntity(BlockPos pos, BlockState state) {
        super(TransportContent.type.get(),pos,state, state.getBlock() instanceof Storage s ?
                Math.ceilDiv(TransportContent.SIZES.getOrDefault(s.name,9),9) : 1);
        name = state.getBlock() instanceof Storage s ? s.name : "pipe";
        pipe = state.getBlock() instanceof Pipe;
        refreshPipe = pipe;
        storage = name.endsWith("_storage_box");
        buffer = name.startsWith("item_buffer");
        int capacity = pipe ? ((Pipe)state.getBlock()).rate : TransportContent.TANKS.getOrDefault(name,0);
        reservoir = capacity > 0 ? new Reservoir(capacity) : null;
        nativeTank = reservoir != null ? new NativeTank(this,reservoir,this::isInput,this::isOutput,id -> true) : null;
    }
    @Override public int getContainerSize() {
        if (buffer) return name.equals("item_buffer") ? 50 : TransportLayout.SMALL_SAVED;
        return super.getContainerSize();
    }

    static boolean accepts(String name, int slot, ItemStack item) {
        if (slot < 0 || item.isEmpty()) return false;
        if (name.endsWith("_storage_box")) return slot < TransportContent.SIZES.getOrDefault(name,0);
        if (name.equals("item_buffer")) return slot < 48 || slot < 50 && item.getItem() instanceof UpgradeItem m
                && !m.fluid && !m.pull;
        if (name.equals("item_buffer_2")) return slot < TransportLayout.SMALL_STOCK ||
                slot < TransportLayout.SMALL_ACTIVE && Upgrades.isItemModule(item);
        if (!TransportContent.TANKS.containsKey(name)) return false;
        if (slot >= 4) return name.equals("tank") && slot < 8 && item.getItem() instanceof UpgradeItem m && m.fluid;
        return (slot == 0 || slot == 2) && FluidSlots.accepts(item,slot == 2,"");
    }
    @Override public boolean canPlaceItem(int slot, ItemStack item) {
        return accepts(name,slot,item);
    }

    @Override public int[] getSlotsForFace(Direction side) {
        if (buffer) return IntStream.range(0, name.equals("item_buffer") ? 48 : TransportLayout.SMALL_STOCK).toArray();
        if (storage) return super.getSlotsForFace(side);
        return !pipe && reservoir != null ? new int[]{0,1,2,3} : new int[0];
    }

    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack item, Direction side) {
        if (!canPlaceItem(slot,item)) return false;
        if (name.equals("item_buffer")) return slot < 48 && TransportLayout.preferred(slot, side.getAxis().isHorizontal());
        if (buffer) return slot < TransportLayout.SMALL_STOCK;
        return storage || slot < 4;
    }

    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        if (name.equals("item_buffer")) {
            if (slot < 0 || slot >= 48) return false;
            boolean horizontal = side.getAxis().isHorizontal();
            if (TransportLayout.preferred(slot,horizontal)) return true;
            // Like TileEntityInventory#canExtractItem, use the other side only when this bank is empty.
            int start = horizontal ? 0 : 24;
            for (int i = start; i < start+24; i++) if (!getItem(i).isEmpty()) return false;
            return true;
        }
        return storage || buffer && slot >= 0 && slot < TransportLayout.SMALL_STOCK
                || !pipe && reservoir != null && (slot == 1 || slot == 3);
    }

    boolean hasSupplement() {
        if (name.equals("item_buffer_2")) {
            for (int i = TransportLayout.SMALL_ACTIVE; i < TransportLayout.SMALL_SAVED; i++)
                if (!getItem(i).isEmpty()) return true;
        } else if (!pipe && reservoir != null) {
            for (int i = 0; i < 4; i++) if (!getItem(i).isEmpty()) return true;
        }
        return false;
    }

    @Override protected AbstractContainerMenu createMenu(int id, Inventory inv) {
        return pipe || name.equals("teleporter") ? null : TransportMenu.server(id,inv,this,false);
    }

    int fluidAmount() { return reservoir == null ? 0 : reservoir.amount(); }

    boolean bucket(Player user, InteractionHand hand, Direction side, ItemStack item) {
        if (reservoir == null || pipe || !user.isAlive() || user.isSpectator()
                || !user.isWithinBlockInteractionRange(worldPosition,1) || !level.mayInteract(user,worldPosition)
                || !user.mayUseItemAt(worldPosition,side,item)) return false;
        String key = key(item);
        boolean draw = key.equals("minecraft:bucket");
        if (!draw && (!key.endsWith("_bucket") || !CELLS.containsKey(key))) return false;
        if (level.isClientSide()) return true;
        if (!canOpen(user)) return true;
        String fluid = draw ? fluidId() : CELLS.get(key);
        String replacement = draw ? ic2.port.logic.FluidContainers.fill(key,fluid) : "minecraft:bucket";
        if (replacement.isEmpty()) return false;
        var result = stack(replacement,1);
        if (draw) {
            if (drain(fluid,1000,true) != 1000 || drain(fluid,1000,false) != 1000) return false;
        } else if (fill(fluid,1000,true) != 1000 || fill(fluid,1000,false) != 1000) return false;
        if (draw || !user.isCreative()) user.setItemInHand(hand,ItemUtils.createFilledResult(item,user,result));
        return true;
    }
    int signal() {
        if (name.equals("teleporter")) return target==null?0:15;
        if (reservoir != null) return reservoir.amount() == 0 ? 0 : 1 + 14*reservoir.amount()/reservoir.capacity;
        if (buffer) {
            int size = name.equals("item_buffer") ? 48 : TransportLayout.SMALL_STOCK;
            int occupied = 0;
            for (int i = 0; i < size; i++) {
                var item = getItem(i);
                if (!item.isEmpty()) occupied += Math.min(64, 64 * item.getCount() / item.getMaxStackSize());
            }
            return occupied == 0 ? 0 : 1 + 14 * occupied / (size * 64);
        }
        return AbstractContainerMenu.getRedstoneSignalFromContainer(this);
    }
    Component status() {
        if (reservoir==null) return target==null? Component.translatable("gui.ic2.unlink") : Component.literal(target.toShortString());
        return Component.literal(reservoir.fluidId()+" "+reservoir.amount()+"/"+reservoir.capacity+" mB");
    }
    @Override public String fluidId() { return reservoir == null ? "" : reservoir.fluidId(); }
    @Override public long fill(String id,long amount,boolean simulate) {
        if (nativeTank==null || !nativeTank.directAccess()) return 0;
        long moved=reservoir.fill(id,amount,simulate);
        if (!simulate && moved>0) setChanged();
        return moved;
    }
    @Override public long drain(String id,long amount,boolean simulate) {
        if (nativeTank==null || !nativeTank.directAccess()) return 0;
        long moved=reservoir.drain(id,amount,simulate);
        if (!simulate && moved>0) setChanged();
        return moved;
    }
    private void cells() {
        FluidSlots.process(this,0,false,reservoir);
        FluidSlots.process(this,2,true,reservoir);
    }

    @Override public boolean hasFluidPort() { return reservoir != null; }
    @Override public NativeTank nativeTank() { return nativeTank; }
    boolean isInput(Direction side) {
        return !pipe || side != null && open(side)
                && getBlockState().getValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(side));
    }
    private boolean isOutput(Direction side) { return isInput(side) && (!pipe || !covered(side)); }
    int coverMask() { return coverMask; }
    boolean covered(Direction side) { return (coverMask & 1 << side.ordinal()) != 0; }

    private int installedCovers() {
        int mask = 0;
        for (int slot = 0; slot < 6; slot++)
            if (pumpRate(key(getItem(slot))) > 0) mask |= 1 << slot;
        return mask;
    }

    @Override public void setChanged() {
        super.setChanged();
        if (!pipe || level == null || level.isClientSide()) return;
        int next = installedCovers();
        if (next == coverMask) return;
        coverMask = next;
        ExternalTank.changed(level, worldPosition);
        BlockState state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return pipe ? ClientboundBlockEntityDataPacket.create(this) : null;
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        if (!pipe) return super.getUpdateTag(registries);
        var tag = new CompoundTag();
        tag.putInt("ic2PipeCovers", coverMask);
        return tag;
    }

    static boolean coverTool(ItemStack tool) { return tool.getItem() instanceof CoverItem; }
    static boolean removesCover(ItemStack tool) { return key(tool).equals("ic2:crowbar"); }

    // The first six slots on pipes belong to the six faces. No hopper may change a cover.
    boolean cover(Player player,Direction side,ItemStack requested,InteractionHand hand) {
        var tool = player.getItemInHand(hand);
        if (!pipe || player.isSpectator() || !player.isAlive() || player.level() != level || !coverTool(tool)
                || !ItemStack.isSameItemSameComponents(requested,tool) || !player.isWithinBlockInteractionRange(worldPosition,1)
                || !level.mayInteract(player,worldPosition) || !player.mayUseItemAt(worldPosition,side,tool)) return false;
        int slot = side.ordinal();
        boolean remove = removesCover(tool);
        if (covered(side) != remove) return false;
        if (level.isClientSide()) return true;
        if (!canOpen(player)) return false;
        if (remove) {
            if (pumpRate(key(getItem(slot))) <= 0) return false;
            var cover = removeItemNoUpdate(slot);
            setChanged();
            Block.popResource(level,worldPosition,cover);
            tool.hurtAndBreak(1,player,hand);
            AudioContent.play(level,worldPosition,"Tools/Crowbar.ogg");
            player.sendOverlayMessage(Component.translatableWithFallback("message.ic2.attachment_removed","Attachment removed"));
        } else {
            if (!getItem(slot).isEmpty()) return false;
            setItem(slot,tool.copyWithCount(1));
            tool.consume(1,player);
            setChanged();
            player.sendOverlayMessage(Component.translatableWithFallback("message.ic2.attachment_placed","Attachment placed"));
        }
        return true;
    }

    private static int pumpRate(String id) {
        return switch (id) {
            case "ic2:pump_lv_cover" -> 640/20;
            case "ic2:pump_mv_cover" -> 2560/20;
            default -> 0;
        };
    }

    private FluidPort neighbor(Direction side) {
        BlockPos next = worldPosition.relative(side);
        return open(side) && level.isLoaded(next) && level.getBlockEntity(next) instanceof FluidPort port
                && TransportContent.open(port,side.getOpposite()) ? port : null;
    }

    private void flow() {
        // As in ItemPumpCover.onTick, only a cover can actively pull from a passive neighbour.
        if (coverMask != 0) {
            for (Direction side : Direction.values()) {
                if (!isInput(side) || !covered(side)) continue;
                var source = neighbor(side);
                int rate = pumpRate(key(getItem(side.ordinal())));
                if (source == null) ExternalTank.transfer(this,side,true,rate,false);
                else if (TransportContent.canDrain(source,side.getOpposite())) Reservoir.transfer(source,this,rate);
            }
        }
        if (reservoir.amount() == 0) return;
        var transfer = new PipeFlow(this,reservoir);
        for (Direction side : Direction.values()) {
            if (!isOutput(side)) continue;
            var target = neighbor(side);
            if (target instanceof TransportEntity unit && unit.pipe) transfer.pipe(unit,unit.reservoir.amount());
            else if (target != null) transfer.outlet(target);
            else if (ExternalTank.transfer(this,side,false,reservoir.amount(),true) > 0)
                transfer.outlet(amount -> ExternalTank.transfer(this,side,false,amount,false));
        }
        transfer.distribute(level.getRandom()::nextInt);
    }

    void link(ItemStack item,Player player) {
        var data = item.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        var origin = data.getLong("ic2Target").map(BlockPos::of).orElse(null);
        if (origin==null || !level.dimension().identifier().toString().equals(data.getStringOr("ic2Dimension",""))) {
            CustomData.update(DataComponents.CUSTOM_DATA,item,tag->{
                tag.putLong("ic2Target",worldPosition.asLong());
                tag.putString("ic2Dimension",level.dimension().identifier().toString());
            });
            player.sendOverlayMessage(Component.literal(worldPosition.toShortString()));
        } else if (!origin.equals(worldPosition) && level.isLoaded(origin) && level.mayInteract(player,origin)
                && level.getBlockEntity(origin) instanceof TransportEntity other && other.name.equals("teleporter")) {
            target=origin; other.target=worldPosition;
            setChanged(); other.setChanged();
            player.sendOverlayMessage(Component.translatable("gui.ic2.linked"));
        } else player.sendOverlayMessage(Component.translatable("gui.ic2.invalid_link"));
    }
    private static int stackWeight(ItemStack stack) {
        return stack.isEmpty()?0:100*stack.getCount()/stack.getMaxStackSize();
    }
    private static int weight(Entity entity,boolean inventory) {
        int weight = switch (entity) {
            case ItemEntity drop -> stackWeight(drop.getItem());
            case Animal ignored -> 100;
            case AbstractBoat ignored -> 100;
            case AbstractMinecart ignored -> 100;
            case Player ignored -> 1000;
            case Ghast ignored -> 2500;
            case WitherBoss ignored -> 5000;
            case EnderDragon ignored -> 10000;
            case Mob ignored -> 500;
            default -> 0;
        };
        if (inventory && entity instanceof LivingEntity living) {
            if (entity instanceof Player player) {
                for (var stack:player.getInventory().getNonEquipmentItems()) weight+=stackWeight(stack);
                weight-=stackWeight(player.getMainHandItem());
            }
            for (var slot:EquipmentSlot.values()) weight+=stackWeight(living.getItemBySlot(slot));
        }
        for (var passenger:entity.getPassengers()) weight+=weight(passenger,inventory);
        return weight;
    }
    @Override public boolean triggerEvent(int id, int data) {
        return AudioContent.receive(level, worldPosition, getBlockState(), id, data) || super.triggerEvent(id, data);
    }

    private void teleport(BlockState state) {
        boolean active=target!=null && EnergyNetwork.signal(level,worldPosition);
        if (active!=state.getValue(LIT)) level.setBlock(worldPosition,state.setValue(LIT,active),Block.UPDATE_CLIENTS);
        if (cooldown>0) {
            AudioContent.cooling(level, worldPosition, state, --cooldown);
            setChanged();
            return;
        }
        if (!active || !level.isLoaded(target) || !(level.getBlockEntity(target) instanceof TransportEntity destination)
                || !destination.name.equals("teleporter") || destination==this) return;
        var range=new AABB(worldPosition).inflate(1,0,1).expandTowards(0,2,0);
        var nearest=level.getEntities((Entity)null,range,e->e.isAlive() && !e.isPassenger() && !e.isSpectator())
                .stream().min(Comparator.comparingDouble(e->e.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(worldPosition)))).orElse(null);
        if (nearest==null) return;
        var stores=new ArrayList<TeleporterStorage>();
        for (var direction:Direction.values()) {
            var adjacent=worldPosition.relative(direction);
            if (level.isLoaded(adjacent) && level.getBlockEntity(adjacent) instanceof TeleporterStorage battery) stores.add(battery);
        }
        int cost=Teleport.cost(weight(nearest,ExperimentalConfig.flag("balance/teleporterUseInventoryWeight",true)),
                Math.sqrt(worldPosition.distSqr(target)));
        if (!Teleport.pay(stores,cost)) return;
        nearest.teleportTo(target.getX()+.5,target.getY()+1.5,target.getZ()+.5);
        AudioContent.teleported(level, worldPosition, target, state);
        destination.cooldown=AudioContent.TELEPORT_COOLDOWN;
        destination.setChanged();
    }
    static void tick(Level level,BlockPos pos,BlockState state,TransportEntity tile) {
        if (tile.nativeTank != null && tile.nativeTank.pending()) return;
        if (tile.pipe) {
            // Foreign capabilities may appear or disappear without any block state update.
            // Stagger the one-second reconciliation across a long pipeline.
            if (tile.refreshPipe || --tile.recheckConnections <= 0) {
                tile.recheckConnections = tile.refreshPipe ? 1 + Math.floorMod(pos.hashCode(),20) : 20;
                tile.refreshPipe = false;
                Pipe.refresh(level, pos);
            }
            if (!tile.isRemoved()) tile.flow();
        }
        else if (tile.reservoir!=null) {
            tile.cells();
            if (tile.name.equals("tank")) for (int i = 4; i < 8; i++)
                ic2.port.MachineContainers.fluidUpgrade(level,pos,tile,tile.getItem(i));
        } else if (tile.name.equals("item_buffer")) {
            boolean left = !tile.getItem(48).isEmpty(), right = !tile.getItem(49).isEmpty();
            int slot = left && (!right || tile.leftNext) ? 48 : 49;
            if (left || right) {
                tile.leftNext = left && right ? !tile.leftNext : left;
                // Preserve a previously installed pulling module for removal without giving it new rights.
                if (accepts(tile.name,slot,tile.getItem(slot))) Upgrades.operate(level,pos,tile,slot);
            }
        } else if (tile.buffer) {
            for (int i = TransportLayout.SMALL_STOCK; i < TransportLayout.SMALL_ACTIVE; i++)
                Upgrades.operate(level,pos,tile,i);
        } else tile.teleport(state);
    }
    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (buffer) out.putInt("ic2BufferVersion",1);
        if (reservoir!=null) {
            out.putString("ic2FluidId",nativeTank.savedFluidId());
            out.putInt("ic2Amount",nativeTank.savedAmount());
        }
        if (pipe && blockedFaces != 0) out.putInt("ic2BlockedFaces", blockedFaces);
        if (target!=null) out.putLong("ic2Target",target.asLong());
        if (cooldown>0) out.putInt("ic2Cooldown",cooldown);
    }
    @Override protected void loadAdditional(ValueInput in) {
        // The render packet never carries inventory data or authoritative tank contents.
        if (pipe && in.getInt("ic2PipeCovers").isPresent() && level != null && level.isClientSide()) {
            coverMask = in.getIntOr("ic2PipeCovers",0) & 63;
            return;
        }
        super.loadAdditional(in);
        if (buffer && in.getIntOr("ic2BufferVersion",0) == 0) {
            var original = getItems();
            var migrated = NonNullList.withSize(original.size(),ItemStack.EMPTY);
            int oldSize = name.equals("item_buffer") ? 27 : 54;
            // Slot numbers from the old menu are never reused as extra working stock.
            for (int i = 0; i < oldSize; i++) {
                var stack = original.get(i);
                if (stack.isEmpty()) continue;
                int next = TransportLayout.migratedIndex(name,i,Upgrades.isItemModule(stack));
                migrated.set(next,stack);
            }
            setItems(migrated);
        }
        if (reservoir!=null && !nativeTank.pending()) {
            String fluid = in.getStringOr("ic2FluidId","");
            reservoir.restore(fluid,fluid.isBlank() ? 0 : Math.clamp(in.getIntOr("ic2Amount",0),0,reservoir.capacity));
        }
        if (pipe) {
            coverMask = installedCovers();
            blockedFaces = in.getIntOr("ic2BlockedFaces", 0) & 63;
            refreshPipe = true;
        }
        long saved=in.getLongOr("ic2Target",Long.MIN_VALUE);
        target=saved==Long.MIN_VALUE?null:BlockPos.of(saved);
        cooldown=Math.clamp(in.getIntOr("ic2Cooldown",0),0,AudioContent.TELEPORT_COOLDOWN);
    }
}
