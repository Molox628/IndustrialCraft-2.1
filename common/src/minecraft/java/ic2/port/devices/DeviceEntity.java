package ic2.port.devices;

import ic2.api.energy.*;
import ic2.api.transport.FluidPort;
import ic2.port.transport.NativeTank;
import ic2.port.EnergyNetwork;
import ic2.port.IndustrialInventory;
import ic2.port.MachineContainers;
import ic2.port.logic.MachineCanner;
import ic2.port.transport.TransportContent;
import ic2.port.energy.EnergizedItem;
import ic2.port.energy.StorageLayout;
import ic2.port.energy.StorageMenu;
import ic2.port.energy.StorageSlots;
import ic2.port.transport.Reservoir;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING_HOPPER;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

public final class DeviceEntity extends IndustrialInventory implements EnergyNode,TeleporterStorage,FluidPort, NativeTank.Owner,DeviceMenu.Source, EnergyLoss.Owner {
    private final NativeTank tankPort;
    @Override public NativeTank nativeTank() { return tankPort; }

    private final EnergyLoss outputLoss = new EnergyLoss();
    @Override public EnergyLoss outputLoss() { return outputLoss; }

    final String name;
    final int tier,capacity;
    private final boolean pad;
    final StorageLayout padLayout;
    private int padMode;
    private boolean previousSignal;
    private static final UUID INVALID_OWNER=new UUID(0,0);
    private UUID owner;
    final SafeDoor door;
    private final java.util.Set<UUID> viewers;
    private int eu;
    boolean priming;
    int progress, credit, offer=1000;
    final Commerce shop;
    private final LoaderGrid grid;
    private final LoaderTickets tickets;
    final Reservoir input;
    String kilnRecipe="";
    private long boosted=Long.MIN_VALUE;
    private boolean waterRecipe;

    @Override public String panel() {
        if (name.equals(DeviceLayout.ELECTROLYZER) && (!getItem(0).isEmpty() || !getItem(1).isEmpty()))
            return DeviceLayout.LEGACY_CELLS;
        return name;
    }
    @Override public String panel(Player player) { return shop==null ? panel() : shop.panel(player); }

    @Override public int field(DeviceLayout.Field field) {
        return switch (field) {
            case EU -> eu;
            case CHUNK_X -> worldPosition.getX()>>4;
            case CHUNK_Z -> worldPosition.getZ()>>4;
            case MAP0, MAP1, MAP2 -> grid==null ? 0 : grid.mask(field.ordinal()-DeviceLayout.Field.MAP0.ordinal());
            case PRICE -> grid==null ? 0 : Math.clamp(Math.round(price()*grid.size()*1000),0,Integer.MAX_VALUE);
            case CAPACITY -> energyCapacity();
            case TIER -> name.equals(DeviceLayout.ENERGY) ? sourceTier() : sinkTier();
            case OFFER -> offer;
            case PAID -> credit;
            case STOCK -> shop==null ? 0 : shop.stock;
            case SALES -> shop==null ? 0 : shop.count;
            case PROGRESS -> progress;
            case DURATION -> name.equals(DeviceLayout.KILN) ? KilnCycle.DURATION : Electrolysis.DURATION;
            case INPUT -> input.amount();
            case INPUT_FLUID -> MachineCanner.fluidCode(waterRecipe ? Electrolysis.INPUT : input.fluidId());
            default -> 0;
        };
    }

    private static String id(BlockState state) { return ((DeviceContent.DeviceBlock)state.getBlock()).name; }
    DeviceEntity(BlockPos pos,BlockState state) {
        super(DeviceContent.type.get(),pos,state,switch(id(state)) {
            case "personal_chest" -> 6;
            case WorkbenchMenu.NAME -> 4;
            default -> 1;
        });
        name=id(state);
        door=name.equals(DeviceLayout.CHEST) ? new SafeDoor() : null;
        viewers=door==null ? null : new java.util.HashSet<>();
        shop=name.equals(DeviceLayout.TRADE) || name.equals(DeviceLayout.ENERGY) ? new Commerce(this) : null;
        grid=name.equals(DeviceLayout.LOADER) ? new LoaderGrid() : null;
        tickets=grid==null ? null : new LoaderTickets();
        input = new Reservoir(name.equals("coke_kiln_grate") ? 64000 : 8000);
        tankPort = !hasFluidPort() ? null : new NativeTank(this,input,
                side -> side != null && name.equals(DeviceLayout.ELECTROLYZER),
                side -> side != null && name.equals(DeviceLayout.GRATE) && openFluidFace(side),
                "minecraft:water"::equals);
        pad=name.startsWith("chargepad_");
        padLayout=pad ? StorageLayout.valueOf(name.toUpperCase(java.util.Locale.ROOT)) : null;
        tier=pad ? padLayout.tier : switch(name) {
            case "tesla_coil","electrolyzer" -> 2;
            default -> 1;
        };
        capacity=pad ? padLayout.capacity : switch(name) {
            case "electrolyzer" -> 32_000;
            case "magnetizer" -> 100;
            case "chunk_loader" -> 2500;
            case "energy_o_mat" -> 10000;
            case "tesla_coil" -> 10_000;
            default -> 0;
        };
    }
    public boolean permits(Player player) {
        return owner==null || owner.equals(player.getUUID()) || (shop!=null || door!=null) && Commerce.admin(player);
    }

    @Override public boolean canOpen(Player player) {
        return (door==null || permits(player)) && super.canOpen(player);
    }

    /** A personal safe can be dismantled only when empty. Shops return all their physical slots. */
    public boolean wrenchCanRemove(Player player) {
        if (door==null && shop==null || level==null || player.level()!=level || isRemoved()) return false;
        if (level.isClientSide()) return true;
        if (!permits(player) || level.getBlockEntity(worldPosition)!=this) return false;
        if (door!=null && !isEmpty()) {
            player.sendOverlayMessage(Component.translatable("gui.ic2.device.nonempty_safe"));
            return false;
        }
        return true;
    }

    private void updateSafe() {
        var state=getBlockState();
        boolean open=!viewers.isEmpty();
        if (!isRemoved() && level!=null && state.getValue(LIT)!=open && level.getBlockEntity(worldPosition)==this)
            level.setBlock(worldPosition,state.setValue(LIT,open),Block.UPDATE_CLIENTS);
    }
    @Override public void startOpen(ContainerUser user) {
        super.startOpen(user);
        if (viewers!=null && level instanceof ServerLevel && user instanceof Player player
                && !player.isSpectator() && permits(player)
                && viewers.add(player.getUUID())) updateSafe();
    }
    @Override public void stopOpen(ContainerUser user) {
        super.stopOpen(user);
        if (viewers!=null && level instanceof ServerLevel && user instanceof Player player
                && viewers.remove(player.getUUID())) updateSafe();
    }
    static void tickSafe(Level level,BlockPos pos,BlockState state,DeviceEntity tile) {
        if (level instanceof ServerLevel server) {
            // A restart or disconnect must not leave an empty cabinet open.
            if (state.getValue(LIT) && server.getGameTime()%20==0) {
                tile.viewers.removeIf(id -> {
                    var player=server.getPlayerByUUID(id);
                    return player==null || !(player.containerMenu instanceof DeviceMenu menu)
                            || !menu.viewing(tile) || !tile.stillValid(player);
                });
                tile.updateSafe();
            }
            return;
        }
        var sound=tile.door.tick(state.getValue(LIT));
        if (sound!=SafeDoor.Sound.NONE)
            level.playLocalSound(pos,sound==SafeDoor.Sound.OPEN ? net.minecraft.sounds.SoundEvents.CHEST_OPEN
                    : net.minecraft.sounds.SoundEvents.CHEST_CLOSE,net.minecraft.sounds.SoundSource.BLOCKS,
                    .5f,.9f+level.getRandom().nextFloat()*.1f,false);
    }

    /** Mirrors the privileged inventory view that IC² gives a neighboring personal block. */
    boolean canSupply(DeviceEntity buyer) {
        if (door==null || buyer.shop==null || level!=buyer.level || !(level instanceof ServerLevel server)
                || INVALID_OWNER.equals(owner) || INVALID_OWNER.equals(buyer.owner)) return false;
        if (buyer.owner==null) return owner==null;
        if (owner==null) {
            owner=buyer.owner;
            setChanged();
        }
        if (owner.equals(buyer.owner)) return true;
        var players=server.getServer().getPlayerList();
        var online=players.getPlayer(buyer.owner);
        return online!=null ? Commerce.admin(online)
                : players.isOp(new net.minecraft.server.players.NameAndId(buyer.owner,""));
    }

    boolean canDeliver(ItemStack product) {
        return fits(3,product) && getItem(3).getCount()+product.getCount()<=64;
    }
    void deliver(ItemStack product) { add(3,product); }
    void assign(Player player) {
        if (owner==null) { owner=player.getUUID(); setChanged(); }
    }
    @Override public boolean stillValid(Player player) { return (shop!=null || permits(player)) && (!name.equals("nuke") || progress==0) && super.stillValid(player); }
    @Override public int getContainerSize() { return pad ? 2 : WorkbenchMenu.NAME.equals(name) ? WorkbenchMenu.SIZE : super.getContainerSize(); }
    @Override public int[] getSlotsForFace(Direction side) {
        if (name.equals(WorkbenchMenu.NAME)) return java.util.stream.IntStream.range(0,WorkbenchMenu.SIZE)
                .filter(i -> i<18 || i>=27).toArray();
        if (pad) return new int[]{0,1};
        if (name.equals(DeviceLayout.TRADE)) return new int[]{2,3};
        if (name.equals(DeviceLayout.ENERGY)) return new int[]{1,2};
        if (grid!=null) return new int[]{3};
        if (name.equals(DeviceLayout.HATCH)) return getBlockState().getValue(FACING)==side ? new int[]{0} : new int[0];
        if (name.equals(DeviceLayout.KILN)) return new int[]{1};
        if (name.equals(DeviceLayout.NUKE)) return progress==0 ? new int[]{0,1} : new int[0];
        if (name.equals(DeviceLayout.ELECTROLYZER)) return new int[]{1};
        if (name.equals(DeviceLayout.MAGNETIZER) || name.equals(DeviceLayout.GRATE)) return new int[0];
        return (name.equals("personal_chest") || name.endsWith("_o_mat"))?new int[0]:super.getSlotsForFace(side);
    }
    @Override public boolean canPlaceItemThroughFace(int slot,ItemStack stack,Direction side) {
        if (name.equals(WorkbenchMenu.NAME)) return (slot<18 || slot>=27) && canPlaceItem(slot,stack);
        if (pad) return StorageSlots.canInsert(slot,stack,tier,side);
        if (name.equals(DeviceLayout.TRADE)) return slot==2 && canPlaceItem(slot,stack);
        if (name.equals(DeviceLayout.ENERGY)) return (slot==1 || slot==2) && canPlaceItem(slot,stack);
        if (grid!=null) return slot==3 && canPlaceItem(slot,stack);
        if (name.equals(DeviceLayout.HATCH)) return getBlockState().getValue(FACING)==side && canPlaceItem(slot,stack);
        if (name.equals(DeviceLayout.ELECTROLYZER) || name.equals(DeviceLayout.MAGNETIZER)) return false;
        return !name.equals("personal_chest") && !name.endsWith("_o_mat") && canPlaceItem(slot,stack);
    }
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack item,Direction face) {
        if (name.equals(DeviceLayout.TRADE)) return slot==3;
        if (name.equals(DeviceLayout.ENERGY)) return slot==2;
        if (grid!=null) return slot==3;
        if (pad) return StorageSlots.canExtract(this,slot,face);
        return (name.equals("electrolyzer") || name.equals("coke_kiln")) && slot==1;
    }
    @Override public boolean canPlaceItem(int slot, ItemStack item) {
        if (name.equals(WorkbenchMenu.NAME)) return WorkbenchMenu.accepts(this,level,slot,item);
        if (name.equals("itnt") || name.equals(DeviceLayout.NUKE) && progress!=0) return false;
        if (shop!=null && slot==(name.equals(DeviceLayout.TRADE) ? 2 : 1))
            return !item.isEmpty() && ItemStack.isSameItemSameComponents(getItem(0),item);
        if (DeviceLayout.supports(name)) return DeviceMenu.accepts(name,slot,item,
                name.equals(DeviceLayout.ENERGY) ? sourceTier() : sinkTier(),"");
        if (capacity==0) return true;
        if (pad) return StorageSlots.accepts(slot,item,tier);
        if (slot==3) return !name.equals("tesla_coil") && EnergizedItem.isBattery(item,tier);
        return false;
    }
    String itemId(int slot) { return key(getItem(slot)); }
    boolean canProduce(ItemStack product) { return fits(1,product); }
    void produce(ItemStack product) { add(1,product); }
    Component status() {
        if (name.equals("coke_kiln")) return Component.literal(progress+"/1800 t");
        if (name.equals("coke_kiln_grate")) return Component.literal(input.amount()+" / 64000 mB");
        if (name.equals("energy_o_mat")) return Component.literal(offer+" EU · "+credit+" EU");
        return getName().copy().append(" · "+eu+"/"+capacity+" EU"+(name.equals("electrolyzer")
                ?" · "+input.amount()+" mB · "+progress+"/200":""));
    }
    public boolean openFluidFace(Direction face) {
        return name.equals(DeviceLayout.ELECTROLYZER)
                || name.equals(DeviceLayout.GRATE) && face==getBlockState().getValue(FACING);
    }
    @Override public boolean hasFluidPort() { return name.equals(DeviceLayout.ELECTROLYZER) || name.equals(DeviceLayout.GRATE); }
    @Override public long fill(String id,long amount,boolean simulate) {
        if (isRemoved() || nativeTransferPending()) return 0;
        if (!name.equals("electrolyzer") || !"minecraft:water".equals(id)) return 0;
        long moved=input.fill(id,amount,simulate);
        if (!simulate && moved>0) setChanged();
        return moved;
    }
    @Override public long drain(String id,long amount,boolean simulate) {
        if (isRemoved() || nativeTransferPending()) return 0;
        if (!name.equals("coke_kiln_grate")) return 0;
        long drained=input.drain(id,amount,simulate);
        if (!simulate && drained>0) setChanged();
        return drained;
    }
    @Override public String fluidId(){return name.equals("coke_kiln_grate")?input.fluidId():"";}
    @Override public int storedEu(){return pad?eu:0;}
    @Override public void useEu(int amount){extractEu(amount);}
    @Override public int sourceTier() {
        if (name.equals(DeviceLayout.ENERGY)) return Math.min(14,tier+powerUpgrades("ic2:transformer_upgrade"));
        return pad ? tier : -1;
    }
    private int powerUpgrades(String id) {
        if (name.equals(DeviceLayout.ENERGY)) return itemId(5).equals(id) ? Math.min(64,getItem(5).getCount()) : 0;
        if (grid==null && !name.equals(DeviceLayout.MAGNETIZER)) return 0;
        int count=0;
        for (int i=5; i<=8; i++) if (itemId(i).equals(id)) count+=Math.min(64,getItem(i).getCount());
        return count;
    }
    private int energyCapacity() { return capacity+10000*powerUpgrades("ic2:energy_storage_upgrade"); }
    @Override public int sinkTier() {
        if (name.equals(DeviceLayout.ENERGY)) return 14;
        return capacity>0 ? Math.min(14,tier+powerUpgrades("ic2:transformer_upgrade")) : -1;
    }
    @Override public int availableEu(){return name.equals("energy_o_mat") || pad && eu>=EnergyNode.packetSize(tier)?eu:0;}
    @Override public int demandedEu() {
        int space=Math.max(0,energyCapacity()-eu);
        return name.equals("energy_o_mat") ? Math.min(credit,space) : space;
    }
    @Override public boolean emitsTo(Side side) {
        return sourceTier()>=0 && side.name().equals(getBlockState().getValue(pad ? FACING_HOPPER : FACING).name());
    }
    @Override public boolean acceptsFrom(Side side) {
        return pad ? StorageLayout.padAccepts(Side.valueOf(getBlockState().getValue(FACING_HOPPER).name()),side) : !emitsTo(side);
    }
    @Override public void insertEu(int amount) {
        if (amount<0 || amount>demandedEu()) throw new IllegalArgumentException();
        if (name.equals("energy_o_mat")) credit-=amount;
        eu+=amount; setChanged();
    }
    @Override public void extractEu(int amount) {
        if (amount<0 || amount>eu) throw new IllegalArgumentException();
        eu-=amount; setChanged();
    }
    private FluidPort adjacentTank(Direction side) {
        BlockPos target=worldPosition.relative(side);
        if (!level.isLoaded(target) || !(level.getBlockEntity(target) instanceof FluidPort tank)
                || !TransportContent.open(tank,side.getOpposite())) return null;
        String id=BuiltInRegistries.BLOCK.getKey(level.getBlockState(target).getBlock()).toString();
        return switch (id) {
            case "ic2:tank","ic2:bronze_tank","ic2:iron_tank","ic2:steel_tank","ic2:iridium_tank" -> tank;
            default -> null;
        };
    }
    private boolean splitWater() {
        if (input.amount()>0) waterRecipe=true;
        boolean ready=eu>=Electrolysis.COST && input.amount()>=Electrolysis.WATER;
        var cycle=Electrolysis.advance(eu,progress,input,ready ? adjacentTank(Direction.DOWN) : null,
                ready ? adjacentTank(Direction.UP) : null);
        eu=cycle.energy();
        if (cycle.progress()!=progress) {
            progress=cycle.progress();
            setChanged();
        }
        for (int i=5; i<=8; i++) {
            var module=getItem(i);
            if (!module.isEmpty() && canPlaceItem(i,module))
                MachineContainers.fluidUpgrade(level,worldPosition,this,module);
        }
        return cycle.active();
    }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) {
        if (DeviceLayout.supports(name)) return new DeviceMenu(id,player,this);
        if (name.equals(WorkbenchMenu.NAME)) return new WorkbenchMenu(id,player,this,worldPosition);
        if (!pad) return super.createMenu(id,player);
        return StorageMenu.server(id,player,padLayout,this,this::storedEu,() -> padMode,mode -> {
            padMode=mode;
            setChanged();
            updatePadSignal();
        });
    }
    boolean padSignal() { return StorageLayout.padSignal(padMode,getBlockState().getValue(LIT)); }
    private void updatePadSignal() {
        boolean output=padSignal();
        if (previousSignal!=output) {
            previousSignal=output;
            level.updateNeighborsAt(worldPosition,getBlockState().getBlock(),null);
        }
    }
    private void tickPad(Level level,BlockPos pos,BlockState state) {
        int used=EnergizedItem.transfer(getItem(0),tier,eu,false);
        eu-=used;
        int received=StorageSlots.discharge(getItem(1),tier,capacity-eu);
        eu+=received;
        if (used>0 || received>0) setChanged();
        if (((level.getGameTime()+pos.asLong())&1L)==0) {
            // Match the plate's contact surface. A player jumping over it is not in contact.
            int x=pos.getX(), y=pos.getY(), z=pos.getZ();
            boolean active=false;
            if (eu>0) for (Player player : level.getEntitiesOfClass(Player.class,new AABB(x,y+.93,z,x+1,y+1,z+1))) {
                if (player.isSpectator() || !player.isAlive()) continue;
                active=true;
                int paid=StorageSlots.chargePlayer(player,tier,eu);
                if (paid>0) extractEu(paid);
                break;
            }
            if (active!=state.getValue(LIT)) level.setBlock(pos,state.setValue(LIT,active),Block.UPDATE_CLIENTS);
        }
        updatePadSignal();
        EnergyNetwork.enqueue(level,pos,this);
    }
    static boolean protectedSuit(LivingEntity target) {
        return ic2.port.equipment.Hazmat.complete(target);
    }
    private static final net.minecraft.core.particles.DustParticleOptions SPARK =
            new net.minecraft.core.particles.DustParticleOptions(0x1a1aff, 1);

    private boolean shock(ServerLevel server) {
        if (eu<=0 || !EnergyNetwork.signal(level,worldPosition)) return false;
        eu--;
        if (++progress%32==0 && eu>=400) {
            int damage=eu/400;
            for(var mob:level.getEntitiesOfClass(LivingEntity.class,new AABB(worldPosition).inflate(4))) {
                if (!protectedSuit(mob) && mob.hurtServer(server,ic2.port.equipment.Hazmat.electricity(server),damage)) {
                    eu-=damage*400;
                    var random = server.getRandom();
                    for (int i=0; i<damage; i++) {
                        server.sendParticles(SPARK,true,false,
                                mob.getX()+random.nextFloat()-.5, mob.getY()+random.nextFloat()*2-1,
                                mob.getZ()+random.nextFloat()-.5, 1,0,0,0,0);
                    }
                    break;
                }
            }
        }
        return true;
    }
    boolean canBoost() { return eu>=MagneticPole.COST; }
    void boost(int cost) {
        if (cost>0) extractEu(cost);
        boosted=level.getGameTime()+1;
    }
    private static double price() {
        return ic2.port.config.ExperimentalConfig.number("balance/euPerChunk",1);
    }
    @Override public boolean event(Player player,int button) {
        if (shop!=null) return shop.event(player,button);
        if (grid==null || !grid.toggle(button)) return false;
        tickets.invalidate();
        setChanged();
        return true;
    }
    private boolean loadArea(ServerLevel server) {
        int previous=grid.owed();
        int cost=grid.payment(eu,price());
        boolean active=cost>=0;
        if (active) eu-=cost;
        if (previous!=grid.owed()) setChanged();
        tickets.update(server,worldPosition,grid,active);
        for (int i=5; i<=8; i++) {
            if (!getItem(i).isEmpty() && canPlaceItem(i,getItem(i)))
                ic2.port.transport.Upgrades.operate(level,worldPosition,this,i);
        }
        return active;
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state) {
        if (tickets!=null && level instanceof ServerLevel server) tickets.release(server,worldPosition,true);
        super.preRemoveSideEffects(pos,state);
    }
    @Override public void setRemoved() {
        if (tickets!=null && level instanceof ServerLevel server) tickets.release(server,worldPosition,false);
        super.setRemoved();
    }
    static void tick(Level level,BlockPos pos,BlockState state,DeviceEntity tile) {
        if (tile.nativeTransferPending()) return;
        if (tile.name.equals("nuke") || tile.name.equals("itnt")) {
            IndustrialCharge.tick((ServerLevel)level,pos,state,tile);
            return;
        }
        if (tile.name.equals("coke_kiln")) {
            if (level.getGameTime()%20==0) {
                boolean lit=Kiln.run(level,tile);
                if (lit!=state.getValue(LIT)) level.setBlock(pos,state.setValue(LIT,lit),Block.UPDATE_CLIENTS);
            }
            return;
        }
        if (tile.shop!=null) tile.shop.tick(level);
        if (tile.capacity==0) return;
        if (tile.pad) { tile.tickPad(level,pos,state); return; }
        int old=tile.eu;
        int transfer=tile.shop!=null ? 0 : tile.grid!=null || tile.name.equals(DeviceLayout.ELECTROLYZER) || tile.name.equals(DeviceLayout.MAGNETIZER)
                ? StorageSlots.discharge(tile.getItem(3),tile.sinkTier(),tile.demandedEu())
                : EnergizedItem.transfer(tile.getItem(3),tile.tier,tile.demandedEu(),true);
        tile.eu+=transfer;
        boolean lit=switch(tile.name) {
            case "electrolyzer" -> tile.splitWater();
            case "chunk_loader" -> tile.loadArea((ServerLevel)level);
            case "energy_o_mat" -> {
                int used=EnergizedItem.transfer(tile.getItem(2),tile.sourceTier(),tile.eu,false);
                tile.eu-=used;
                yield used>0;
            }
            case "tesla_coil" -> tile.shock((ServerLevel)level);
            case "magnetizer" -> tile.boosted>=level.getGameTime();
            default -> false;
        };
        if (lit!=state.getValue(LIT)) level.setBlock(pos,state.setValue(LIT,lit),Block.UPDATE_CLIENTS);
        if (old!=tile.eu || transfer>0) tile.setChanged();
        EnergyNetwork.enqueue(level,pos,tile);
    }
    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        EnergyNetwork.saveLoss(out, outputLoss);
        if (name.equals(DeviceLayout.TRADE)) {
            out.putInt("ic2TradeCount",shop.count);
            if (shop.infinite) out.putBoolean("ic2Infinite",true);
        }
        if (owner!=null) out.putString("ic2Owner",owner.toString());
        if (grid!=null) {
            out.putIntArray("ic2Chunks",grid.snapshot());
            out.putInt("ic2ChunkFraction",grid.owed());
        }
        out.putInt("ic2Credit",credit); out.putInt("ic2Offer",offer);
        out.putInt("ic2Energy",eu);
        if (pad) out.putInt("ic2Mode",padMode);
        if (name.equals("coke_kiln_grate")) {
            out.putString("ic2FluidId",input.fluidId());
            out.putInt("ic2Amount",input.amount());
        } else out.putInt("ic2Water",input.amount());
        if (!kilnRecipe.isEmpty()) out.putString("ic2KilnRecipe",kilnRecipe);
        out.putInt("ic2Progress",progress);
    }
    @Override protected void loadAdditional(ValueInput in) {
        if (nativeTransferPending()) return;
        super.loadAdditional(in);
        EnergyNetwork.loadLoss(in, outputLoss);
        try {
            owner=in.getString("ic2Owner").map(UUID::fromString).orElse(null);
        } catch (IllegalArgumentException invalid) {
            // A malformed owner must not turn an occupied private inventory into an unowned one.
            owner=INVALID_OWNER;
        }
        if (name.equals(DeviceLayout.TRADE)) {
            shop.count=Math.max(0,in.getIntOr("ic2TradeCount",0));
            shop.infinite=in.getBooleanOr("ic2Infinite",false);
        }
        eu=Math.clamp(in.getIntOr("ic2Energy",0),0,name.equals(DeviceLayout.ENERGY) ? capacity+64*10000 : grid!=null || name.equals(DeviceLayout.MAGNETIZER) ? capacity+256*10000 : capacity);
        kilnRecipe=name.equals(DeviceLayout.KILN) ? in.getStringOr("ic2KilnRecipe","") : "";
        waterRecipe=false;
        if (pad) padMode=in.getIntOr("ic2Mode",0)==1 ? 1 : 0;
        input.restore(name.equals("coke_kiln_grate")?"ic2:creosote":"minecraft:water",
                Math.clamp(in.getIntOr("ic2Amount",in.getIntOr("ic2Water",0)),0,input.capacity));
        if (grid!=null) {
            grid.restore(in.getIntOr("ic2Radius",0),in.getIntArray("ic2Chunks").orElse(new int[0]),
                    in.getIntOr("ic2ChunkFraction",0));
            tickets.invalidate();
        }
        credit=Math.max(0,in.getIntOr("ic2Credit",0));
        offer=Math.max(100,in.getIntOr("ic2Offer",1000));
        progress=Math.max(0,in.getIntOr("ic2Progress",0))%(name.equals("electrolyzer")?200:name.equals("coke_kiln")?1800:name.equals("nuke")?301:name.equals("itnt")?61:32);
    }
}
