package ic2.port.crops;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import ic2.port.energy.EnergizedItem;
import ic2.port.logic.FluidContainers;
import ic2.port.logic.MachineCanner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;

final class CropEntity extends BlockEntity {
    private static final List<Direction> SIDES = List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST);
    private static final ResourceKey<DamageType> BITE = ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.parse("ic2:crop_eating"));
    private static final TagKey<Item> METAL = TagKey.create(Registries.ITEM, Identifier.parse("ic2:crop_metal_armor"));
    final Plot plot = new Plot(CropContent.DISABLED);
    private boolean eaten;
    private boolean refreshFrame;

    CropEntity(BlockPos pos, BlockState state) { super(CropContent.cropType.get(), pos, state); }

    private final CropClimate climate = new CropClimate();
    private Plot.Terrain terrain() { return climate.measure(level, worldPosition, plot); }

    private Random random() { return new Random(level.getRandom().nextLong()); }
    private void sync() {
        refreshFrame = false;
        if (plot.crop() != Crop.EATINGPLANT) eaten = false;
        var current = getBlockState();
        if (current.getValue(CropSticksBlock.FRAME) != plot.frame())
            level.setBlock(worldPosition, current.setValue(CropSticksBlock.FRAME, plot.frame()), Block.UPDATE_ALL);
        setChanged();
    }
    void tick() {
        // Legacy NBT does not include the blockstate used for rendering in 26.4.
        // Wait until the chunk is live before notifying clients and redstone neighbours.
        if (refreshFrame) sync();
        if ((level.getGameTime() + worldPosition.hashCode()) % Plot.INTERVAL != 0) return;
        var env = terrain();
        var random = random();
        var neighbours = new ArrayList<Plot>(4);
        if (plot.crossing() && plot.seed() == null) for (Direction direction : SIDES) {
            var pos = worldPosition.relative(direction);
            if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof CropEntity crop) neighbours.add(crop.plot);
        }
        if (plot.crop() == Crop.EATINGPLANT && plot.size() > 1) feed(env, random);
        if (plot.tick(env, neighbours, random)) {
            var pos = worldPosition.relative(SIDES.get(random.nextInt(4)));
            if (level.isLoaded(pos)) {
                if (level.getBlockEntity(pos) instanceof CropEntity crop) {
                    plot.infest(crop.plot, random);
                    crop.sync();
                } else if (level.isEmptyBlock(pos)) {
                    var soil = level.getBlockState(pos.below()).getBlock();
                    if (soil == Blocks.DIRT || soil == Blocks.FARMLAND || soil == Blocks.GRASS_BLOCK) {
                        level.setBlockAndUpdate(pos.below(), Blocks.GRASS_BLOCK.defaultBlockState());
                        level.setBlockAndUpdate(pos, Blocks.SHORT_GRASS.defaultBlockState());
                    }
                }
            }
        }
        sync();
    }
    private void feed(Plot.Terrain env, Random random) {
        if (!(level instanceof ServerLevel server)) return;
        if (eaten) Block.popResource(level, worldPosition, new ItemStack(Items.ROTTEN_FLESH));
        eaten = false;
        var box = new AABB(worldPosition).inflate(.5, 0, .5).expandTowards(0, 1, 0);
        var targets = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && !e.isSpectator() && !(e instanceof Player p && p.isCreative()));
        if (targets.isEmpty()) return;
        LivingEntity target = targets.get(random.nextInt(targets.size()));
        target.setDeltaMovement((worldPosition.getX() + .5 - target.getX()) * .5,
                Math.min(-.05, target.getDeltaMovement().y), (worldPosition.getZ() + .5 - target.getZ()) * .5);
        var bite = new DamageSource(server.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(BITE));
        target.hurtServer(server, bite, plot.size() * 2f);
        boolean metal = false;
        if (target instanceof Player) for (var slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
            if (target.getItemBySlot(slot).is(METAL)) metal = true;
        }
        if (!metal) {
            target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 64, 50));
            target.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 64));
            target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 64));
        }
        level.playSound(null, worldPosition, net.minecraft.sounds.SoundEvents.GENERIC_EAT.value(),
                net.minecraft.sounds.SoundSource.BLOCKS, 1f, .9f + random.nextFloat() * .1f);
        eaten = true;
        plot.feed(env);
    }

    boolean interact(ItemStack stack, Player player, InteractionHand hand) {
        if (stack.getItem() == CropContent.analyzer.get()) {
            var card = plot.crop();
            if (card == null || player.isShiftKeyDown()) return false;
            // ItemCropnalyzer.onItemUseFirst displays a reading after ANY positive discharge.
            if (!EnergizedItem.consume(stack, Math.min(900, EnergizedItem.charge(stack)))) return false;
            var env = terrain();
            var state = plot.state();
            player.sendSystemMessage(Component.translatable("crop.ic2.reading.name",
                    Component.translatable("crop.ic2." + card.id()), card.discoveredBy()));
            player.sendSystemMessage(Component.translatable("crop.ic2.reading.size", plot.size(), card.maxSize));
            player.sendSystemMessage(Component.translatable("crop.ic2.reading.nutrients", state.fertilizer()));
            player.sendSystemMessage(Component.translatable("crop.ic2.reading.water", state.water()));
            player.sendSystemMessage(Component.translatable("crop.ic2.reading.weed_ex", state.herbicide()));
            player.sendSystemMessage(Component.translatable("crop.ic2.reading.points", state.points(),
                    card.duration(plot.size(), env.air(), env.swampOrMountain())));
            return true;
        }
        String item = CropContent.key(stack);
        switch (item) {
            case "ic2:crop_stick" -> {
                if (!plot.doubleSticks()) return false;
                stack.consume(1, player);
            }
            case "ic2:weeding_trowel" -> {
                int removed = plot.weed();
                if (removed == 0) return false;
                Block.popResource(level, worldPosition, CropContent.stack("ic2:weed", removed));
            }
            case "ic2:fertilizer" -> {
                if (plot.seed() == null) return false;
                // TileEntityCrop.rightClick consumes a manual dose even if the plot already has 100+.
                plot.fertilize(true);
                stack.consume(1, player);
            }
            case "ic2:water_cell", "ic2:weed_ex_cell", "ic2:partial_water_cell", "ic2:partial_weed_ex_cell" -> {
                if (!CropCell.apply(plot, player, hand, stack)) return true;
            }
            default -> {
                // TileEntityCrop consumes the interaction for any fluid handler. In particular a
                // bucket cannot supply a fraction, and a wrong fluid must not trigger a harvest.
                if (item.equals("ic2:fluid_cell") || item.equals("minecraft:bucket")
                        || FluidContainers.CELLS.containsKey(item) || MachineCanner.PORTABLES.containsKey(item))
                    return true;
                boolean bag = stack.getItem() instanceof SeedBag;
                Seed seed = bag ? SeedBag.read(stack) : Seed.base(item);
                if (seed == null || !plot.plant(seed, bag, terrain())) return false;
                terrain();
                stack.consume(1, player);
            }
        }
        sync();
        return true;
    }
    void contact(LivingEntity living) {
        if (plot.seed() == null) return;
        if (plot.crop() == Crop.VENOMILIA && plot.size() == 5 && (!living.isShiftKeyDown() || level.getRandom().nextInt(50) == 0)) {
            living.addEffect(new MobEffectInstance(MobEffects.POISON, (5 + level.getRandom().nextInt(10)) * 20));
            plot.releasePoison();
            sync();
        }
        if (living.isSprinting() && plot.crop() != Crop.REED && plot.crop() != Crop.STICKREED && plot.crop() != Crop.WEED
                && level.getRandom().nextInt(100) == 0 && level.getRandom().nextInt(40) > plot.seed().resistance()) {
            plot.clear();
            level.setBlockAndUpdate(worldPosition.below(), Blocks.DIRT.defaultBlockState());
        }
    }
    void pick(Player player) {
        if (plot.crop() == Crop.WEED) return;
        if (!player.isShiftKeyDown() && plot.crop() == Crop.VENOMILIA) contact(player);
        if (plot.seed() == null && !plot.crossing()) return;
        dropSeeds();
        plot.clear();
        eaten = false;
        sync();
    }
    private void dropSeeds() {
        if (plot.crossing()) Block.popResource(level, worldPosition, new ItemStack(CropContent.sticks.get()));
        Seed seed = plot.seed();
        if (seed == null) return;
        var random = random();
        int count = plot.seedCount(random);
        for (int i = 0; i < count; i++) {
            String vanilla = seed.vanillaSeed();
            int amount = switch (vanilla) {
                case "pumpkin_seeds" -> 1 + random.nextInt(3);
                case "melon_seeds" -> 1 + random.nextInt(2);
                default -> 1;
            };
            Block.popResource(level, worldPosition, vanilla.isEmpty() ? SeedBag.create(seed) : CropContent.stack(vanilla, amount));
        }
    }
    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level != null && !level.isClientSide()) dropSeeds();
        super.preRemoveSideEffects(pos, state);
    }
    void harvest(Player player) {
        if (!player.isShiftKeyDown() && plot.crop() == Crop.VENOMILIA) contact(player);
        for (var item : harvest()) Block.popResource(level, worldPosition, item);
    }
    List<ItemStack> harvest() {
        var drops = plot.harvest(level.hasNeighborSignal(worldPosition), random());
        sync();
        return drops.stream().map(drop -> CropContent.stack(drop.item(), drop.count())).toList();
    }
    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        var state = plot.state();
        if (state.seed() != null) {
            out.putString("crop", state.seed().crop().id());
            out.putInt("growth", state.seed().growth());
            out.putInt("gain", state.seed().gain());
            out.putInt("resistance", state.seed().resistance());
            out.putInt("scan", state.seed().scan());
            climate.save(out, plot.crop());
        }
        out.putInt("size", state.size());
        out.putInt("points", state.points());
        out.putInt("water", state.water());
        out.putInt("fertilizer", state.fertilizer());
        out.putInt("herbicide", state.herbicide());
        out.putBoolean("crossing", state.crossing());
        out.putBoolean("eaten", eaten);
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        // Old IC2 tile payloads and saves from the first 26.4 builds use different field names.
        Crop crop = "ic2".equals(in.getStringOr("cropOwner", "ic2"))
                ? Crop.find(in.getStringOr("crop", in.getStringOr("cropId", ""))) : null;
        Seed seed = crop == null || CropContent.DISABLED.contains(crop) ? null : new Seed(crop,
                Math.clamp(in.getIntOr("growth", in.getIntOr("statGrowth", 0)), 0, 31),
                Math.clamp(in.getIntOr("gain", in.getIntOr("statGain", 0)), 0, 31),
                Math.clamp(in.getIntOr("resistance", in.getIntOr("statResistance", 0)), 0, 31),
                Math.clamp(in.getIntOr("scan", in.getIntOr("scanLevel", 0)), 0, 4));
        plot.restore(new Plot.State(seed, in.getIntOr("size", in.getIntOr("currentSize", 1)),
                in.getIntOr("points", in.getIntOr("growthPoints", 0)),
                in.getIntOr("water", in.getIntOr("storageWater", 0)),
                in.getIntOr("fertilizer", in.getIntOr("storageNutrients", 0)),
                in.getIntOr("herbicide", in.getIntOr("storageWeedEX", 0)),
                in.getBooleanOr("crossing", in.getBooleanOr("crossingBase", false))));
        climate.restore(in, plot.crop());
        eaten = plot.crop() == Crop.EATINGPLANT && in.getBooleanOr("eaten", in.childOrEmpty("customData").getBooleanOr("eaten", false));
        refreshFrame = getBlockState().getValue(CropSticksBlock.FRAME) != plot.frame();
    }
}
