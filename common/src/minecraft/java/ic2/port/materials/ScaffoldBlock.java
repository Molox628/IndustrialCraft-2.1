package ic2.port.materials;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class ScaffoldBlock extends Block {
    private static final VoxelShape SHAPE=Block.box(.5,0,.5,15.5,16,15.5);
    final boolean metal;
    private final boolean reinforced;
    private final int support;

    ScaffoldBlock(Properties p,boolean metal,boolean reinforced) {
        super(p.noCollision().noOcclusion().randomTicks().sound(metal ? BlockSoundSets.METAL : BlockSoundSets.WOOD)
                .strength(metal ? (reinforced ? 1f : .8f) : (reinforced ? .6f : .5f),
                        metal ? (reinforced ? 8f : 6f) : (reinforced ? .24f : .12f)));
        this.metal=metal;
        this.reinforced=reinforced;
        support=metal ? (reinforced ? ScaffoldSupport.REINFORCED_IRON : ScaffoldSupport.IRON)
                : (reinforced ? ScaffoldSupport.REINFORCED_WOOD : ScaffoldSupport.WOOD);
    }

    @Override protected VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
        return SHAPE;
    }

    @Override protected void entityInside(BlockState state,Level level,BlockPos pos,Entity entity,
                                          InsideBlockEffectApplier effects,boolean movement) {
        if (!(entity instanceof LivingEntity)) return;
        entity.fallDistance=0;
        var velocity=entity.getDeltaMovement();
        double vertical=entity instanceof Player player && player.isShiftKeyDown()
                ? (entity.isInWater() ? .02 : .08) : entity.horizontalCollision ? .2 : Math.max(velocity.y,-.07);
        entity.setDeltaMovement(Math.clamp(velocity.x,-.15,.15),vertical,Math.clamp(velocity.z,-.15,.15));
    }

    private static int cell(LevelReader level,BlockPos pos) {
        if (pos.getY()<level.getMinY()) return ScaffoldSupport.AIR;
        if (!level.hasChunkAt(pos)) return ScaffoldSupport.UNLOADED;
        BlockState state=level.getBlockState(pos);
        if (state.getBlock() instanceof ScaffoldBlock scaffold) return scaffold.support;
        return state.isRedstoneConductor(level,pos) ? ScaffoldSupport.GROUND : ScaffoldSupport.AIR;
    }

    private ScaffoldSupport.Result supportAt(LevelReader level,BlockPos pos) {
        return ScaffoldSupport.evaluate((x,y,z)->cell(level,new BlockPos(x,y,z)),pos.getX(),pos.getY(),pos.getZ(),support);
    }

    @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos) {
        return supportAt(level,pos)==ScaffoldSupport.Result.SUPPORTED;
    }
    @Override protected void onPlace(BlockState state,Level level,BlockPos pos,BlockState old,boolean moved) {
        if (level instanceof ServerLevel server) server.scheduleTick(pos,this,1);
    }
    @Override protected void neighborChanged(BlockState state,Level level,BlockPos pos,Block other,Orientation direction,boolean moved) {
        if (level instanceof ServerLevel server) server.scheduleTick(pos,this,1);
    }
    @Override protected void randomTick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random) {
        if (random.nextInt(8)==0) tick(state,level,pos,random);
    }
    @Override protected void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random) {
        if (!level.getBlockState(pos).is(this)) return;
        switch (supportAt(level,pos)) {
            case UNKNOWN -> level.scheduleTick(pos,this,40);
            case UNSUPPORTED -> level.destroyBlock(pos,true);
            case SUPPORTED -> {}
        }
    }

    @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,
                                                    Player player,InteractionHand hand,BlockHitResult hit) {
        int cost=metal?1:2;
        if (reinforced || player.isShiftKeyDown() || stack.getCount()<cost ||
                !(metal ? BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(MaterialContent.id("iron_fence"))
                        : stack.is(Items.STICK)) || !level.mayInteract(player,pos)
                || !player.mayUseItemAt(pos,hit.getDirection(),stack)) return InteractionResult.PASS;
        BlockPos base=pos.below();
        while (cell(level,base)>0) base=base.below();
        if (cell(level,base)!=ScaffoldSupport.GROUND) return InteractionResult.PASS;
        var id=MaterialContent.id(metal?"reinforced_iron_scaffold":"reinforced_wood_scaffold");
        var upgraded=BuiltInRegistries.BLOCK.getOptional(id).orElseThrow().defaultBlockState();
        if (!level.isClientSide() && level.getBlockState(pos).is(this) && level.setBlock(pos,upgraded,UPDATE_ALL))
            stack.consume(cost,player);
        return InteractionResult.SUCCESS;
    }

    @Override protected void attack(BlockState state,Level level,BlockPos pos,Player player) {
        ItemStack stack=player.getMainHandItem();
        if (level.isClientSide() || !(stack.getItem() instanceof BlockItem item)
                || !(item.getBlock() instanceof ScaffoldBlock)) return;
        while (pos.getY()<=level.getMaxY() && level.getBlockState(pos).getBlock() instanceof ScaffoldBlock)
            pos=pos.above();
        if (pos.getY()>level.getMaxY() || !level.mayInteract(player,pos) ||
                !player.mayUseItemAt(pos,Direction.UP,stack) || !level.getBlockState(pos).canBeReplaced()) return;
        var hit=new BlockHitResult(Vec3.atBottomCenterOf(pos),Direction.UP,pos.below(),false);
        stack.useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,hit));
    }
}
