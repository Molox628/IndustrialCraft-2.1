package ic2.port.crops;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.event.events.common.InteractionEvent;
import ic2.port.config.ExperimentalConfig;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

public final class CropContent {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create("ic2", Registries.BLOCK);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create("ic2", Registries.ITEM);
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create("ic2", Registries.BLOCK_ENTITY_TYPE);
    static Supplier<BlockEntityType<CropEntity>> cropType;
    static Supplier<BlockEntityType<FarmMachineEntity>> machineType;
    static Supplier<Block> sticks, harvester, matron;
    static Supplier<Item> bag, analyzer;
    static final Set<Crop> DISABLED = EnumSet.noneOf(Crop.class);

    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2", name); }
    private static Item.Properties item(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name)));
    }
    private static BlockBehaviour.Properties block(String name) {
        return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, id(name)));
    }
    static String key(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(); }
    static ItemStack stack(String name, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse(name)).orElseThrow(), count);
    }
    private static Supplier<Block> machine(String name) {
        var block = BLOCKS.<Block>register(name, () -> new FarmMachineBlock(block(name).strength(2,10)
                .pushReaction(PushReaction.IMMOVEABLE)));
        ITEMS.register(name, () -> new BlockItem(block.get(), item(name).useBlockDescriptionPrefix()));
        return block;
    }

    public static ItemStack creativeSeed(String id) {
        Crop crop = Crop.find(id);
        if (crop == null || DISABLED.contains(crop)) return ItemStack.EMPTY;
        return SeedBag.create(new Seed(crop,1,1,1,4));
    }

    public static void register() {
        for (String id : ExperimentalConfig.text("agriculture/disabledCrops", "").split(",")) {
            Crop crop = Crop.find(id.strip().replaceFirst("^ic2:", ""));
            if (crop != null && crop != Crop.WEED) DISABLED.add(crop);
        }
        sticks = BLOCKS.register("crop_stick", () -> new CropSticksBlock(block("crop_stick").strength(.8f,.2f).sound(BlockSoundSets.GRASS)
                .noCollision().noOcclusion().pushReaction(PushReaction.POPPED).lightLevel(CropSticksBlock::light)));
        ITEMS.register("crop_stick", () -> new BlockItem(sticks.get(), item("crop_stick").useBlockDescriptionPrefix()));
        cropType = TYPES.register("crop_stick", () -> new BlockEntityType<>(CropEntity::new, Set.of(sticks.get())));
        bag = ITEMS.register("crop_seed_bag", () -> new SeedBag(item("crop_seed_bag").stacksTo(1)));
        analyzer = ITEMS.register("cropnalyzer", () -> new Cropnalyzer(item("cropnalyzer").stacksTo(1)));
        ITEMS.register("weeding_trowel", () -> new Item(item("weeding_trowel").stacksTo(1)));
        ITEMS.register("terra_wart", () -> new TerraWart(item("terra_wart")));
        for (String name : Set.of("fertilizer", "weed_ex_cell", "milk_wart", "oil_berry", "hops"))
            ITEMS.register(name, () -> new Item(item(name)));
        ITEMS.register("partial_water_cell", () -> new CropCell(item("partial_water_cell"), CropCell.WATER));
        ITEMS.register("partial_weed_ex_cell", () -> new CropCell(item("partial_weed_ex_cell"), CropCell.WEED_EX));
        harvester = machine("crop_harvester");
        matron = machine("cropmatron");
        machineType = TYPES.register("crop_machine", () -> new BlockEntityType<>(FarmMachineEntity::new,
                Set.of(harvester.get(), matron.get())));
        BLOCKS.register();
        ITEMS.register();
        TYPES.register();
        FarmMenu.register();
        AnalyzerMenu.register();
    }
    private CropContent() {}
}
