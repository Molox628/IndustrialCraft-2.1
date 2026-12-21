package ic2.port.devices;

import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.BlockEvent;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import ic2.port.energy.PowerItem;
import ic2.port.energy.StorageLayout;
import ic2.port.energy.StorageMenu;
import ic2.port.energy.StorageSlots;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING_HOPPER;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

public final class DeviceContent {
    static RegistrySupplier<BlockEntityType<DeviceEntity>> type;
    static RegistrySupplier<Block> fence,bricks;
    static RegistrySupplier<Item> coke;
    static RegistrySupplier<net.minecraft.server.level.TicketType> tickets;
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2",name); }
    private static Item.Properties item(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM,id(name)));
    }
    public static void register() {
        WorkbenchMenu.register();
        PrimedCharge.register();
        DeviceMenu.register();
        var blocks=DeferredRegister.create("ic2",Registries.BLOCK);
        var items=DeferredRegister.create("ic2",Registries.ITEM);
        var types=DeferredRegister.create("ic2",Registries.BLOCK_ENTITY_TYPE);
        var valid=new java.util.ArrayList<RegistrySupplier<DeviceBlock>>();
        for(String name:List.of("chargepad_batbox","chargepad_cesu","chargepad_mfe","chargepad_mfsu",
                "electrolyzer","magnetizer","tesla_coil","personal_chest","industrial_workbench",
                "itnt","nuke","chunk_loader","coke_kiln","coke_kiln_grate","coke_kiln_hatch","trade_o_mat","energy_o_mat")) {
            var block=blocks.register(name,()->name.startsWith("chargepad_") ? new ChargepadBlock(name)
                    : name.equals(DeviceLayout.LOADER) ? new DownDevice(name)
                    : name.equals(DeviceLayout.HATCH) || name.equals(DeviceLayout.GRATE) || name.equals(DeviceLayout.ENERGY)
                    ? new SixSidedDevice(name) : new DeviceBlock(name));
            valid.add(block);
            items.register(name,()->name.startsWith("chargepad_")
                    ? new PowerItem(block.get(),item(name).useBlockDescriptionPrefix(),
                            StorageLayout.valueOf(name.toUpperCase(java.util.Locale.ROOT)))
                    : new BlockItem(block.get(),item(name).useBlockDescriptionPrefix()));
        }
        var ticketTypes=DeferredRegister.create("ic2",Registries.TICKET_TYPE);
        tickets=ticketTypes.register("chunk_loader",()->new net.minecraft.server.level.TicketType(60,
                net.minecraft.server.level.TicketType.FLAG_PERSIST | net.minecraft.server.level.TicketType.FLAG_LOADING
                        | net.minecraft.server.level.TicketType.FLAG_SIMULATION
                        | net.minecraft.server.level.TicketType.FLAG_KEEP_DIMENSION_ACTIVE));
        ticketTypes.register();
        bricks=blocks.register("refractory_bricks",()->new Block(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                .setId(ResourceKey.create(Registries.BLOCK,id("refractory_bricks"))).strength(2,6)));
        items.register("refractory_bricks",()->new BlockItem(bricks.get(),item("refractory_bricks").useBlockDescriptionPrefix()));
        coke=items.register("coke",()->new Item(item("coke")));
        fence=blocks.<Block>register("iron_fence",()->new MagnetFence(BlockBehaviourProps.fence()));
        items.register("iron_fence",()->new BlockItem(fence.get(),item("iron_fence").useBlockDescriptionPrefix()));
        items.register("containment_box",()->new Toolbox(item("containment_box"),true));
        items.register("tool_box",()->new Toolbox(item("tool_box")));
        type=types.register("device",()->{
            var all=new HashSet<Block>();
            for (var entry:valid) all.add(entry.get());
            return new BlockEntityType<>(DeviceEntity::new,all);
        });
        blocks.register(); items.register(); types.register();
        BlockEvent.BREAK.register((level,pos,state,player)->state.getBlock() instanceof DeviceBlock block
                && block.privateDevice() && level.getBlockEntity(pos) instanceof DeviceEntity chest
                && !chest.permits(player) ? EventResult.interruptFalse() : EventResult.pass());
    }
    private static final class BlockBehaviourProps {
        static net.minecraft.world.level.block.state.BlockBehaviour.Properties device(String name) {
            boolean personal=name.equals(DeviceLayout.CHEST) || name.endsWith("_o_mat");
            var properties=net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .setId(ResourceKey.create(Registries.BLOCK,id(name)))
                    .strength(personal ? -1.0f : 2f,personal ? 3_600_000 : 10)
                    .pushReaction(PushReaction.IMMOVEABLE);
            if (name.equals("nuke") || name.equals("itnt"))
                return properties.strength(0,0).sound(net.minecraft.world.level.block.sounds.BlockSoundSets.GRASS);
            return name.equals(DeviceLayout.CHEST) ? properties.noOcclusion() : properties;
        }
        static net.minecraft.world.level.block.state.BlockBehaviour.Properties fence() {
            return net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .setId(ResourceKey.create(Registries.BLOCK,id("iron_fence"))).strength(5,10).noOcclusion();
        }
    }
    static class DeviceBlock extends BaseEntityBlock {
        private static final VoxelShape CABINET=Block.box(1,0,1,15,16,15);
        final String name;
        DeviceBlock(String name) {
            super(BlockBehaviourProps.device(name));
            this.name=name;
            if (this instanceof DownDevice)
                registerDefaultState(defaultBlockState().setValue(FACING_HOPPER,
                        name.equals(DeviceLayout.LOADER) ? Direction.NORTH : Direction.DOWN).setValue(LIT,false));
            else if (this instanceof SixSidedDevice)
                registerDefaultState(defaultBlockState().setValue(FACING,switch (name) {
                    case DeviceLayout.HATCH -> Direction.UP;
                    case DeviceLayout.GRATE -> Direction.DOWN;
                    default -> Direction.NORTH;
                }).setValue(LIT,false));
            else registerDefaultState(defaultBlockState().setValue(HORIZONTAL_FACING,Direction.NORTH).setValue(LIT,false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
            builder.add(HORIZONTAL_FACING,LIT);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(HORIZONTAL_FACING,context.getHorizontalDirection().getOpposite());
        }
        @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) {
            return name.equals(DeviceLayout.CHEST) ? CABINET : super.getShape(state,level,pos,context);
        }
        boolean shop() { return name.equals("trade_o_mat") || name.equals("energy_o_mat"); }
        boolean privateDevice() { return shop() || name.equals("personal_chest"); }
        @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity by,ItemStack stack) {
            super.setPlacedBy(level,pos,state,by,stack);
            if (name.equals(WorkbenchMenu.NAME) && !level.isClientSide() && level.getBlockEntity(pos) instanceof DeviceEntity tile)
                WorkbenchMenu.equip(tile,stack);
            if (privateDevice() && by instanceof Player player && level.getBlockEntity(pos) instanceof DeviceEntity chest)
                chest.assign(player);
        }
        @Override protected List<ItemStack> getDrops(BlockState state,LootParams.Builder context) {
            var drops = super.getDrops(state,context);
            if (name.equals(DeviceLayout.TRADE) && state.getValue(LIT)) {
                drops=new java.util.ArrayList<>(drops);
                drops.add(new ItemStack(BuiltInRegistries.ITEM.getValue(id("remote_interface_upgrade"))));
            }
            if (name.equals(WorkbenchMenu.NAME))
                for (var stack : drops) if (stack.is(asItem())) WorkbenchMenu.markPlaced(stack);
            return drops;
        }
        @Override public DeviceEntity newBlockEntity(BlockPos pos, BlockState state) { return type.get().create(pos,state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> actual) {
            if (name.equals(DeviceLayout.CHEST)) return createTickerHelper(actual,type.get(),DeviceEntity::tickSafe);
            if (level.isClientSide() || name.equals("industrial_workbench")) return null;
            return createTickerHelper(actual,type.get(),DeviceEntity::tick);
        }
        private boolean charge() { return name.equals("itnt") || name.equals("nuke"); }

        @Override protected void onExplosionHit(BlockState state,ServerLevel level,BlockPos pos,
                net.minecraft.world.level.Explosion explosion,java.util.function.BiConsumer<ItemStack,BlockPos> drops) {
            if(charge() && explosion.getBlockInteraction()!=net.minecraft.world.level.Explosion.BlockInteraction.KEEP && explosion.getBlockInteraction()!=net.minecraft.world.level.Explosion.BlockInteraction.TRIGGER_BLOCK
                    && level.getBlockEntity(pos) instanceof DeviceEntity tile
                    && IndustrialCharge.prime(level,pos,tile,explosion.getIndirectSourceEntity(),true)) return;
            super.onExplosionHit(state,level,pos,explosion,drops);
        }

        @Override public BlockState playerWillDestroy(Level level,BlockPos pos,BlockState state,Player player) {
            var result=super.playerWillDestroy(level,pos,state,player);
            if(name.equals("itnt") && level instanceof ServerLevel server
                    && level.getBlockEntity(pos) instanceof DeviceEntity tile)
                IndustrialCharge.prime(server,pos,tile,player,false);
            return result;
        }

        @Override protected void onProjectileHit(Level level,BlockState state,BlockHitResult hit,
                net.minecraft.world.entity.projectile.Projectile projectile) {
            if (charge() && level instanceof ServerLevel server
                    && projectile instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow arrow
                    && arrow.isOnFire() && arrow.mayInteract(server,hit.getBlockPos())
                    && level.getBlockEntity(hit.getBlockPos()) instanceof DeviceEntity tile)
                IndustrialCharge.prime(server,hit.getBlockPos(),tile,arrow.getOwner() instanceof LivingEntity owner?owner:null,false);
            else super.onProjectileHit(level,state,hit,projectile);
        }

        @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,
                Player player,InteractionHand hand,BlockHitResult hit) {
            if (charge() && (stack.is(net.minecraft.world.item.Items.FLINT_AND_STEEL)
                    || stack.is(net.minecraft.world.item.Items.FIRE_CHARGE))) {
                if (player.isSpectator() || !level.mayInteract(player,pos) || !player.mayUseItemAt(pos,hit.getDirection(),stack))
                    return InteractionResult.FAIL;
                if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof DeviceEntity tile
                        && IndustrialCharge.prime(server,pos,tile,player,false)) {
                    if (stack.is(net.minecraft.world.item.Items.FLINT_AND_STEEL)) stack.hurtAndBreak(1,player,hand);
                    else stack.consume(1,player);
                }
                return InteractionResult.SUCCESS;
            }
            if (name.equals(DeviceLayout.TRADE) && !state.getValue(LIT)
                    && stack.is(BuiltInRegistries.ITEM.getValue(id("remote_interface_upgrade")))) {
                if (!level.isClientSide() && !player.isSpectator() && level.mayInteract(player,pos)
                        && level.setBlock(pos,state.setValue(LIT,true),Block.UPDATE_CLIENTS))
                    stack.consume(1,player);
                return InteractionResult.SUCCESS;
            }
            return super.useItemOn(stack,state,level,pos,player,hand,hit);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) {
            if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof DeviceEntity tile)) return InteractionResult.SUCCESS;
            if (shop()) {
                if (!player.isSpectator() && tile.shop.matches(player.getMainHandItem())) {
                    tile.shop.buy(player);
                    return InteractionResult.SUCCESS;
                }
                tile.shop.updateStock();
            } else if (!tile.permits(player)) {
                player.sendOverlayMessage(Component.translatable("gui.ic2.denied"));
                return InteractionResult.FAIL;
            }
            if (privateDevice() && !player.isSpectator()) tile.assign(player);
            if (name.equals(WorkbenchMenu.NAME)) {
                if (player instanceof net.minecraft.server.level.ServerPlayer server) WorkbenchMenu.open(server,tile);
            } else if (DeviceLayout.supports(name)) {
                if (player instanceof net.minecraft.server.level.ServerPlayer server && tile.stillValid(player))
                    dev.architectury.registry.menu.MenuRegistry.openExtendedMenu(server,tile);
            } else {
                if (!name.equals("tesla_coil") && !name.equals("itnt")) player.openMenu(tile);
                if (tile.capacity>0 || name.startsWith("coke_kiln")) player.sendOverlayMessage(tile.status());
            }
            return InteractionResult.SUCCESS;
        }
        @Override protected void affectNeighborsAfterRemoval(BlockState state,ServerLevel level,BlockPos pos,boolean moved) {
            Containers.updateNeighboursAfterDestroy(state,level,pos);
        }
    }
    private static final class SixSidedDevice extends DeviceBlock {
        SixSidedDevice(String name) { super(name); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
            builder.add(FACING,LIT);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING,context.getNearestLookingDirection().getOpposite());
        }
        @Override protected BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING,rotation.rotate(state.getValue(FACING)));
        }
        @Override protected BlockState mirror(BlockState state, Mirror mirror) {
            return state.setValue(FACING,mirror.mirror(state.getValue(FACING)));
        }
    }
    private static class DownDevice extends DeviceBlock {
        DownDevice(String name) { super(name); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
            builder.add(FACING_HOPPER,LIT);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            for (Direction look : context.getNearestLookingDirections()) {
                if (look != Direction.DOWN) return defaultBlockState().setValue(FACING_HOPPER,look.getOpposite());
            }
            return defaultBlockState();
        }
        @Override protected BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING_HOPPER,rotation.rotate(state.getValue(FACING_HOPPER)));
        }
        @Override protected BlockState mirror(BlockState state, Mirror mirror) {
            return state.setValue(FACING_HOPPER,mirror.mirror(state.getValue(FACING_HOPPER)));
        }
    }
    /** A pad's top is reserved for players. The five other faces can be selected with a wrench. */
    private static final class ChargepadBlock extends DownDevice {
        private static final VoxelShape PLATE=Block.box(0,0,0,16,15,16);
        ChargepadBlock(String name) { super(name); }
        @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) {
            return PLATE;
        }
        @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
        @Override protected int getAnalogOutputSignal(BlockState state,Level level,BlockPos pos,Direction side) {
            return level.getBlockEntity(pos) instanceof DeviceEntity tile ? (int)(15L * tile.storedEu() / tile.capacity) : 0;
        }
        @Override protected boolean isSignalSource(BlockState state) { return true; }
        @Override protected int getSignal(BlockState state,BlockGetter level,BlockPos pos,Direction side) {
            return level.getBlockEntity(pos) instanceof DeviceEntity tile && tile.padSignal() ? 15 : 0;
        }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) {
            if (!level.isClientSide() && level.getBlockEntity(pos) instanceof DeviceEntity tile)
                StorageMenu.open(player,tile,tile.padLayout);
            return InteractionResult.SUCCESS;
        }
        @Override protected List<ItemStack> getDrops(BlockState state,LootParams.Builder context) {
            var drops = super.getDrops(state,context);
            if (context.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof DeviceEntity tile)
                StorageSlots.retain(drops,this,tile.storedEu());
            return drops;
        }
        @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity by,ItemStack stack) {
            super.setPlacedBy(level,pos,state,by,stack);
            if (!level.isClientSide() && level.getBlockEntity(pos) instanceof DeviceEntity tile) {
                int retained = StorageSlots.retained(stack,tile.capacity);
                if (retained > 0 && tile.storedEu() == 0) tile.insertEu(retained);
            }
        }
        @Override public void animateTick(BlockState state,Level level,BlockPos pos,net.minecraft.util.RandomSource random) {
            if (!state.getValue(LIT) || random.nextInt(8) != 0) return;
            for (int i = 0; i < 20; i++)
                level.addParticle(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK,
                        pos.getX()+random.nextDouble(),pos.getY()+.94+random.nextDouble(),pos.getZ()+random.nextDouble(),0,.1,0);
        }
    }
    private DeviceContent(){}
}
