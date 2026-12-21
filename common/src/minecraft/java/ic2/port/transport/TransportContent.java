package ic2.port.transport;

import ic2.api.transport.FluidPort;
import ic2.port.materials.WrenchItem;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

public final class TransportContent {
    static RegistrySupplier<BlockEntityType<TransportEntity>> type;
    private static RegistrySupplier<Item> transmitter;
    static final Map<String,RegistrySupplier<Block>> BOXES = new java.util.LinkedHashMap<>();
    static final Map<String,RegistrySupplier<Block>> PIPES = new java.util.LinkedHashMap<>();
    static final Map<String,Integer> SIZES = Map.of("wooden_storage_box",27,"bronze_storage_box",45,
            "iron_storage_box",45,"steel_storage_box",63,"iridium_storage_box",126,"item_buffer",50,"item_buffer_2",TransportLayout.SMALL_SAVED);
    static final Map<String,Integer> TANKS = Map.of("tank",24000,"bronze_tank",32000,"iron_tank",32000,
            "steel_tank",128000,"iridium_tank",1024000);
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2",name); }
    private static Item.Properties item(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM,id(name)));
    }
    public static void register() {
        TransportMenu.register();
        var blocks = DeferredRegister.create("ic2",Registries.BLOCK);
        var items = DeferredRegister.create("ic2",Registries.ITEM);
        var types = DeferredRegister.create("ic2",Registries.BLOCK_ENTITY_TYPE);
        var names = new java.util.TreeSet<>(TANKS.keySet());
        names.addAll(SIZES.keySet());
        names.add("teleporter");
        for (String name:names) {
            RegistrySupplier<Block> block = blocks.register(name,() -> new Storage(name));
            if (name.endsWith("_storage_box")) BOXES.put(name,block);
        }
        Map.of("tiny",4,"small",6,"medium",8,"large",10).forEach((size,width) -> {
            for (String metal:new String[]{"bronze","steel"}) {
                String name=metal+"_pipe_"+size;
                int rate = (metal.equals("steel")?2:1) * switch (size) {
                    case "tiny" -> 400; case "small" -> 800; case "medium" -> 2400; default -> 4800;
                };
                PIPES.put(name,blocks.register(name,()->new Pipe(name,width,rate,metal.equals("bronze") ? 0xae5111 : 0x808080)));
            }
        });
        for (var entry:blocks) {
            String name=entry.getId().getPath();
            items.register(name,()-> {
                var props = item(name).useBlockDescriptionPrefix();
                return TANKS.containsKey(name) ? new TankItem(entry.get(),props,TANKS.get(name))
                        : new BlockItem(entry.get(),props);
            });
        }
        transmitter=items.register("frequency_transmitter",()->new Item(item("frequency_transmitter").stacksTo(1)) {
            @Override public InteractionResult use(Level level,Player player,InteractionHand hand) {
                if (!level.isClientSide()) {
                    CustomData.update(DataComponents.CUSTOM_DATA,player.getItemInHand(hand),tag -> tag.remove("ic2Target"));
                    player.sendOverlayMessage(Component.translatable("gui.ic2.unlink"));
                }
                return InteractionResult.SUCCESS;
            }
        });
        type=types.register("transport",()->{
            var valid = new HashSet<Block>();
            for (var entry:blocks) valid.add(entry.get());
            return new BlockEntityType<>(TransportEntity::new,valid);
        });
        blocks.register(); items.register(); types.register();
    }
    static final class Storage extends BaseEntityBlock {
        final String name;
        Storage(String name) {
            super(Properties.of().setId(ResourceKey.create(Registries.BLOCK,id(name))).strength(switch (name) {
                        case "wooden_storage_box","iron_storage_box","bronze_storage_box" -> 1;
                        case "steel_tank" -> 4;
                        case "iridium_tank" -> 5;
                        case "iridium_storage_box","bronze_tank","iron_tank" -> 3;
                        default -> 2;
                    },switch (name) {
                        case "iron_storage_box","bronze_storage_box","bronze_tank","iron_tank" -> 15;
                        case "steel_tank","steel_storage_box" -> 20;
                        case "iridium_tank","iridium_storage_box" -> 100;
                        default -> 10;
                    })
                    .pushReaction(PushReaction.IMMOVEABLE));
            this.name=name;
            registerDefaultState(defaultBlockState().setValue(LIT,false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(LIT); }
        @Override public TransportEntity newBlockEntity(BlockPos pos, BlockState state) { return type.get().create(pos,state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> actual) {
            if (level.isClientSide() || name.endsWith("storage_box")) return null;
            return createTickerHelper(actual,type.get(),TransportEntity::tick);
        }
        @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,
                Player player,InteractionHand hand,BlockHitResult hit) {
            if (TANKS.containsKey(name) && level.getBlockEntity(pos) instanceof TransportEntity tank
                    && tank.bucket(player,hand,hit.getDirection(),stack)) return InteractionResult.SUCCESS;
            if (name.equals("teleporter") && stack.is(transmitter.get())) {
                if (!level.isClientSide() && !player.isSpectator() && level.mayInteract(player,pos)
                        && level.getBlockEntity(pos) instanceof TransportEntity tile) tile.link(stack,player);
                return InteractionResult.SUCCESS;
            }
            return super.useItemOn(stack,state,level,pos,player,hand,hit);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) {
            if (!level.isClientSide() && level.getBlockEntity(pos) instanceof TransportEntity unit) {
                if (name.equals("teleporter")) player.sendOverlayMessage(unit.status());
                else TransportMenu.open(player,unit,false);
            }
            return InteractionResult.SUCCESS;
        }
        @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder context) {
            var drops = super.getDrops(state,context);
            if (name.endsWith("_tank") && context.getOptionalParameter(LootContextParams.BLOCK_ENTITY)
                    instanceof TransportEntity tank && tank.nativeTank.droppable() > 0) {
                for (var drop : drops) if (drop.is(asItem()) && drop.getCount() == 1) {
                    CustomData.update(DataComponents.CUSTOM_DATA,drop,tag -> {
                        tag.putString("ic2FluidId",tank.nativeTank.savedFluidId());
                        tag.putInt("ic2Amount",tank.nativeTank.droppable());
                    });
                    break;
                }
            }
            return drops;
        }
        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack item) {
            super.setPlacedBy(level,pos,state,placer,item);
            if (!level.isClientSide() && name.endsWith("_tank") && item.is(asItem())
                    && level.getBlockEntity(pos) instanceof TransportEntity tank && tank.fluidAmount() == 0)
                TankItem.restore(item,tank,TANKS.get(name));
        }
        @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
        @Override protected int getAnalogOutputSignal(BlockState state,Level level,BlockPos pos,Direction side) {
            return level.getBlockEntity(pos) instanceof TransportEntity unit ? unit.signal() : 0;
        }
        @Override protected void affectNeighborsAfterRemoval(BlockState state,ServerLevel level,BlockPos pos,boolean moved) {
            Containers.updateNeighboursAfterDestroy(state,level,pos);
        }
    }
    public static boolean isPipe(BlockState state) { return state.getBlock() instanceof Pipe; }

    /** Port methods are directionless, so callers check the receiving/extracting face first. */
    public static boolean open(FluidPort target, Direction face) {
        return connectsTo(target,face) && ic2.port.automation.AutomationContent.acceptsFluid(target,face);
    }

    // A pump allows input but blocks extraction through the same face, even by an external caller.
    public static boolean canDrain(FluidPort target, Direction face) {
        return open(target,face) && !(target instanceof TransportEntity unit && unit.covered(face));
    }

    private static boolean connectsTo(FluidPort target, Direction face) {
        if (face == null || !target.hasFluidPort()) return false;
        if (target instanceof ic2.port.devices.DeviceEntity device) return device.openFluidFace(face);
        return !(target instanceof TransportEntity unit) || unit.open(face);
    }

    public static boolean canTargetPipe(Level level, BlockPos pos, Direction side, ItemStack tool) {
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof TransportEntity pipe)
                || !isPipe(pipe.getBlockState())) return false;
        if (TransportEntity.coverTool(tool))
            return pipe.covered(side) == TransportEntity.removesCover(tool);
        var next = pos.relative(side);
        if (!WrenchItem.isPrecision(tool) || !level.isLoaded(next)) return false;
        if (level.getBlockEntity(next) instanceof FluidPort target)
            return target instanceof TransportEntity t && isPipe(t.getBlockState()) || connectsTo(target,side.getOpposite());
        // The server checks the actual sided API, which need not be present on a client.
        return level.isClientSide() ? level.getBlockEntity(next) != null
                : ExternalTank.connected(level,next,side.getOpposite());
    }

    public static boolean togglePipe(Player player, BlockPos pos, Direction side, ItemStack wrench) {
        var level = player.level();
        var neighbor = pos.relative(side);
        if (level.isClientSide() || player.isSpectator() || !player.isAlive() || !player.isWithinBlockInteractionRange(pos,1)
                || !WrenchItem.isPrecision(wrench) || !canTargetPipe(level,pos,side,wrench)
                || !level.isLoaded(pos) || !level.isLoaded(neighbor) || !level.mayInteract(player, pos)
                || !level.mayInteract(player, neighbor) || !player.mayUseItemAt(pos, side, wrench)
                || !(level.getBlockEntity(pos) instanceof TransportEntity a) || !isPipe(a.getBlockState())) return false;
        var adjacent = level.getBlockEntity(neighbor);
        Direction back = side.getOpposite();
        if (adjacent instanceof FluidPort port) {
            if (!port.hasFluidPort() || adjacent instanceof ic2.port.devices.DeviceEntity device && !device.permits(player))
                return false;
        } else if (!ExternalTank.connected(level,neighbor,back) || !player.mayUseItemAt(neighbor,back,wrench)) return false;
        TransportEntity b = adjacent instanceof TransportEntity t && isPipe(t.getBlockState()) ? t : null;
        if (b != null && !player.mayUseItemAt(neighbor, back, wrench)) return false;
        boolean blocked = a.open(side) && (b == null || b.open(back));
        a.setBlocked(side, blocked);
        if (b != null) b.setBlocked(back, blocked);
        Pipe.refresh(level, pos);
        if (b != null) Pipe.refresh(level, neighbor);
        return true;
    }

    static final class Pipe extends PipeBlock implements EntityBlock {
        final int rate, tint;
        Pipe(String name,int width,int rate,int tint) {
            super(width,Properties.of().setId(ResourceKey.create(Registries.BLOCK,id(name))).dynamicShape().noOcclusion().strength(1,5)
                    .pushReaction(PushReaction.IMMOVEABLE));
            this.rate=rate;
            this.tint=0xff000000 | tint;
            BlockState state = defaultBlockState();
            for (var property:PROPERTY_BY_DIRECTION.values()) state=state.setValue(property,false);
            registerDefaultState(state);
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
            builder.add(UP,DOWN,NORTH,SOUTH,EAST,WEST);
        }
        // TileEntityFluidPipe uses a plate one tenth of a block deep on each occupied face.
        private static final Map<Direction,VoxelShape> PLATES = Shapes.rotateAll(Block.box(0,0,0,16,16,1.6));
        private VoxelShape coveredShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
            VoxelShape shape = super.getShape(state,world,pos,context);
            if (world.getBlockEntity(pos) instanceof TransportEntity pipe && pipe.coverMask() != 0) {
                for (Direction face : Direction.values())
                    if (pipe.covered(face)) shape = Shapes.or(shape,PLATES.get(face));
            }
            return shape;
        }

        @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
            return coveredShape(state,world,pos,context);
        }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
            // Let the rotation grid reach edges and the back face even on a 4 px pipe.
            if (context instanceof EntityCollisionContext e && e.getEntity() instanceof Player player) {
                for (InteractionHand hand : InteractionHand.values()) {
                    var tool = player.getItemInHand(hand);
                    if (WrenchItem.isPrecision(tool) || TransportEntity.coverTool(tool)) return Shapes.block();
                }
            }
            return coveredShape(state,world,pos,context);
        }

        private static boolean connects(LevelReader level, BlockPos pos, Direction side, BlockPos neighbor, BlockState other) {
            if (!other.hasBlockEntity() || level instanceof Level world && !world.isLoaded(neighbor)) return false;
            if (level.getBlockEntity(pos) instanceof TransportEntity pipe && !pipe.open(side)) return false;
            if (level.getBlockEntity(neighbor) instanceof FluidPort port) return connectsTo(port,side.getOpposite());
            return level instanceof Level world && ExternalTank.connected(world,neighbor,side.getOpposite());
        }

        private static BlockState connections(Level level, BlockPos pos, BlockState state) {
            for (var entry:PROPERTY_BY_DIRECTION.entrySet()) {
                var other=pos.relative(entry.getKey());
                if (level.isLoaded(other))
                    state=state.setValue(entry.getValue(),connects(level,pos,entry.getKey(),other,level.getBlockState(other)));
            }
            return state;
        }
        static void refresh(Level level, BlockPos pos) {
            var state=level.getBlockState(pos);
            if (!(state.getBlock() instanceof Pipe)) return;
            var next=connections(level,pos,state);
            if (next!=state && level.setBlock(pos,next,Block.UPDATE_ALL)) ExternalTank.changed(level,pos);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return connections(context.getLevel(),context.getClickedPos(),defaultBlockState());
        }
        @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,
                Direction side,BlockPos neighbor,BlockState other,RandomSource random) {
            if (level instanceof Level world && world.isClientSide()) return state;
            return state.setValue(PROPERTY_BY_DIRECTION.get(side),connects(level,pos,side,neighbor,other));
        }
        @Override public TransportEntity newBlockEntity(BlockPos pos,BlockState state) { return type.get().create(pos,state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> actual) {
            if (level.isClientSide() || actual!=type.get()) return null;
            return (world,pos,block,tile)->TransportEntity.tick(world,pos,block,(TransportEntity)tile);
        }
        @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                Player player, InteractionHand hand, BlockHitResult hit) {
            Direction face = WrenchItem.selected(pos, hit.getDirection(), hit.getLocation());
            if (face != null && level.getBlockEntity(pos) instanceof TransportEntity pipe && pipe.cover(player,face,stack,hand))
                return InteractionResult.SUCCESS;
            return super.useItemOn(stack,state,level,pos,player,hand,hit);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) {
            var secondary = player.getOffhandItem();
            if (TransportEntity.coverTool(secondary) || WrenchItem.isPrecision(secondary)) return InteractionResult.PASS;
            if (!level.isClientSide() && level.getBlockEntity(pos) instanceof TransportEntity unit)
                player.sendOverlayMessage(unit.status());
            return InteractionResult.SUCCESS;
        }
    }
    private TransportContent(){}
}
