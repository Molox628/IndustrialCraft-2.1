package ic2test.cells;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.network.chat.Component;
import ic2.port.fluids.NativeCells;
import ic2.port.energy.EnergizedItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import static net.minecraft.world.entity.EquipmentSlot.*;

/** Installed items only. The test calls the real server item hooks, attack permission and block loot. */
final class EquipmentCombatProbe extends ServerPlayer {
    private static final BlockPos POS = new BlockPos(7, 215, 13);
    private GameType mode = GameType.SURVIVAL;

    private EquipmentCombatProbe(ServerLevel level, String name) {
        super(level.getServer(), level, new GameProfile(UUID.randomUUID(), name), ClientInformation.createDefault());
        setPos(7.5, 215, 12.5);
    }
    @Override public GameType gameMode() { return mode; }
    @Override public void awardStat(Stat<?> stat, int count) {}

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError("Equipment combat " + message);
    }
    private static ItemStack gear(String id, int eu, int mode) {
        var item = BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("ic2", id)).orElseThrow();
        var stack = new ItemStack(item);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putInt("ic2Charge", eu);
            tag.putInt("ic2Mode", mode);
        });
        return stack;
    }
    private static int eu(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getIntOr("ic2Charge", 0);
    }
    private ItemStack hit(EquipmentCombatProbe target, int eu, boolean active) {
        ItemStack saber = gear("nano_saber", eu, active ? 1 : 0);
        setItemSlot(MAINHAND, saber);
        saber.hurtEnemy(target, this);
        return saber;
    }
    private void combat() {
        var target = new EquipmentCombatProbe(level(), "CombatTarget");
        target.setItemSlot(FEET, gear("nano_boots", 48000, 0));
        target.setItemSlot(LEGS, gear("nano_leggings", 48001, 0));
        target.setItemSlot(CHEST, gear("quantum_chestplate", 300000, 0));
        target.setItemSlot(HEAD, gear("quantum_helmet", 0, 0));

        check(canHarmPlayer(target), "test requires PvP enabled");
        check(eu(hit(target, 8400, false)) == 8400, "off switch");
        var low = hit(target, 399, true);
        check(eu(low) == 399 && low.get(DataComponents.CUSTOM_DATA).copyTag().getIntOr("ic2Mode", 0) == 0,
                "insufficient charge should disable blade");
        check(eu(hit(target, 2399, true)) == 1999 && eu(target.getItemBySlot(FEET)) == 48000,
                "insufficient charge for first part");

        var board = level().getScoreboard();
        var team = board.addPlayerTeam(UUID.randomUUID().toString().substring(0, 12));
        try {
            team.setAllowFriendlyFire(false);
            board.addPlayerToTeam(getScoreboardName(), team);
            board.addPlayerToTeam(target.getScoreboardName(), team);
            check(!canHarmPlayer(target) && eu(hit(target, 8400, true)) == 8000, "friendly-fire guard");
            check(eu(target.getItemBySlot(FEET)) == 48000, "damaged friendly armour");
        } finally {
            board.removePlayerTeam(team);
        }
        for (var type : new GameType[]{GameType.CREATIVE, GameType.SPECTATOR}) {
            target.mode = type;
            check(eu(hit(target, 8400, true)) == 8000 && eu(target.getItemBySlot(FEET)) == 48000, type.toString());
        }
        target.mode = GameType.SURVIVAL;
        mode = GameType.CREATIVE;
        check(eu(hit(target, 1999, true)) == 1999 && eu(target.getItemBySlot(FEET)) == 48000,
                "creative still needs enough EU for each operation");
        target.setItemSlot(FEET, gear("nano_boots", 48001, 0));
        check(eu(hit(target, 2000, true)) == 2000 && eu(target.getItemBySlot(FEET)) == 1,
                "creative attacks must not consume EU");
        mode = GameType.SURVIVAL;
        target.setItemSlot(FEET, gear("nano_boots", 48000, 0));
        target.setItemSlot(LEGS, gear("nano_leggings", 48001, 0));
        target.setItemSlot(HEAD, gear("quantum_helmet", 0, 0));
        check(eu(hit(target, 2400, true)) == 0 && target.getItemBySlot(FEET).isEmpty()
                && eu(target.getItemBySlot(LEGS)) == 48001, "feet before legs");
        check(eu(hit(target, 6500, true)) == 100 && eu(target.getItemBySlot(LEGS)) == 1, "nano cost");
        check(eu(target.getItemBySlot(CHEST)) == 300000 && target.getItemBySlot(HEAD).isEmpty(),
                "tier 3 cannot discharge charged quantum, zero still breaks");
        target.setItemSlot(CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        setItemSlot(CHEST, gear("energy_pack", 2450, 0));
        check(eu(hit(target, 50, true)) == 100 && eu(getItemBySlot(CHEST)) == 0
                && target.getItemBySlot(LEGS).isEmpty() && target.getItemBySlot(CHEST).is(Items.DIAMOND_CHESTPLATE),
                "charge from armour and skip vanilla");
        setItemSlot(CHEST, ItemStack.EMPTY);
        var saber = gear("nano_saber", 80, 1);
        setItemSlot(MAINHAND, saber);
        var state = Blocks.COBWEB.defaultBlockState();
        mode = GameType.CREATIVE;
        check(!saber.canDestroyBlock(state, level(), POS, this), "creative block breaking");
        mode = GameType.SURVIVAL;
        check(saber.canDestroyBlock(state, level(), POS, this), "survival block breaking");
        saber.mineBlock(level(), state, POS, this);
        check(eu(saber) == 0, "80 EU for mining");
    }

    private int collect(Item expected) {
        int count = 0;
        for (var drop : level().getEntitiesOfClass(ItemEntity.class, new AABB(POS).inflate(1))) {
            if (drop.getItem().is(expected)) count += drop.getItem().getCount();
            drop.discard();
        }
        return count;
    }
    private void harvest(Block block, int mode, int start, int left, Item expected, int quantity) {
        var saw = gear("chainsaw", start, mode);
        setItemSlot(MAINHAND, saw);
        level().setBlockAndUpdate(POS, block.defaultBlockState());
        check(gameMode.destroyBlock(POS) && level().isEmptyBlock(POS), "destroy " + block);
        int drops = collect(expected);
        check(eu(saw) == left && drops == quantity, block + " drops=" + drops + " EU=" + eu(saw));
    }
    private void shearing() {
        check(level().isEmptyBlock(POS) && level().getEntitiesOfClass(ItemEntity.class,
                new AABB(POS).inflate(1)).isEmpty(), "test site occupied");
        try {
            harvest(Blocks.OAK_LEAVES, 0, 100, 0, Items.OAK_LEAVES, 1);
            harvest(Blocks.OAK_LEAVES, 1, 100, 0, Items.OAK_LEAVES, 0);
            harvest(Blocks.OAK_LEAVES, 0, 99, 99, Items.OAK_LEAVES, 0);
            harvest(Blocks.COBWEB, 0, 100, 0, Items.COBWEB, 1);
            harvest(Blocks.OAK_LOG, 0, 100, 0, Items.OAK_LOG, 1);
            var sheep = new Sheep(EntityTypes.SHEEP, level());
            sheep.setPos(7.5, 215, 13.5);
            var saw = gear("chainsaw", 200, 1);
            setItemSlot(MAINHAND, saw);
            saw.interactLivingEntity(this, sheep, InteractionHand.MAIN_HAND);
            check(sheep.readyForShearing() && eu(saw) == 200, "shearing disabled");
            saw = gear("chainsaw", 200, 0);
            setItemSlot(MAINHAND, saw);
            saw.interactLivingEntity(this, sheep, InteractionHand.MAIN_HAND);
            check(!sheep.readyForShearing() && eu(saw) == 100, "shearing enabled");
        } finally {
            collect(Items.AIR);
            level().setBlockAndUpdate(POS, Blocks.AIR.defaultBlockState());
        }
    }
    // The fixture has no connection. Suppress packets while keeping the actual effect map.
    @Override protected void onEffectAdded(MobEffectInstance effect, Entity cause) {}
    @Override protected void onEffectUpdated(MobEffectInstance effect, boolean reset, Entity cause) {}
    @Override protected void onEffectsRemoved(java.util.Collection<MobEffectInstance> effects) {}

    private static ItemStack item(String name) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("ic2", name)).orElseThrow());
    }

    private void wearMask() {
        setItemSlot(HEAD, item("hazmat_helmet"));
        setItemSlot(CHEST, item("hazmat_chestplate"));
        setItemSlot(LEGS, item("hazmat_leggings"));
        setItemSlot(FEET, item("rubber_boots"));
    }

    private void exposure() {
        var radiation = BuiltInRegistries.MOB_EFFECT.get(Identifier.fromNamespaceAndPath("ic2","radiation")).orElseThrow();
        for (String row : new String[]{
                "60 100 uranium_pellet legacy_uranium_pellet",
                "150 100 uranium_235 tiny_uranium_235 plutonium tiny_plutonium",
                "10 90 uranium_238 tiny_uranium_238",
                "300 100 mox_pellet legacy_mox_pellet",
                "2 90 rtg_pellet",
                "10 100 depleted_uranium depleted_dual_uranium depleted_quad_uranium depleted_mox depleted_dual_mox depleted_quad_mox",
                "10 100 uranium_fuel_rod dual_uranium_fuel_rod quad_uranium_fuel_rod mox_fuel_rod dual_mox_fuel_rod quad_mox_fuel_rod"}) {
            String[] fields = row.split(" ");
            for (int i = 2; i < fields.length; i++) {
                var stack = item(fields[i]);
                stack.setCount(stack.getMaxStackSize());
                stack.inventoryTick(level(), this, null);
                var effect = getEffect(radiation);
                check(effect != null && effect.getDuration() == 20 * Integer.parseInt(fields[0])
                        && effect.getAmplifier() == Integer.parseInt(fields[1]), "exposure " + fields[i]);
                int first = effect.getDuration();
                stack.inventoryTick(level(), this, MAINHAND);
                check(getEffect(radiation).getDuration() == first, "exposure added duration " + fields[i]);
                removeEffect(radiation);
            }
        }
        for (var name : new String[]{"uranium_ore","crushed_uranium","purified_uranium","fuel_rod","lithium_fuel_rod"})
            item(name).inventoryTick(level(), this, null);
        var box = item("containment_box");
        var source = item("tiny_plutonium");
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(java.util.List.of(source)));
        box.inventoryTick(level(), this, MAINHAND);
        check(!hasEffect(radiation), "sealed box or inert material irradiated player");

        wearMask();
        source.inventoryTick(level(), this, null);
        check(!hasEffect(radiation), "full hazmat");
        var exposed = new Sheep(EntityTypes.SHEEP, level());
        exposed.setPos(position());
        for (var slot : new net.minecraft.world.entity.EquipmentSlot[]{FEET,LEGS,CHEST,HEAD})
            exposed.setItemSlot(slot, getItemBySlot(slot).copy());
        float before = exposed.getHealth();
        radiation.value().applyEffectTick(level(), exposed, 100);
        check(exposed.getHealth() == before - 1.5f, "an existing radiation effect still damages a sealed wearer");
        setItemSlot(LEGS, gear("quantum_leggings", 1, 0));
        source.inventoryTick(level(), this, null);
        check(!hasEffect(radiation), "mixed hazmat");
        setItemSlot(LEGS, gear("quantum_leggings", 0, 0));
        source.inventoryTick(level(), this, null);
        check(hasEffect(radiation), "uncharged quantum cannot seal the suit");
        removeEffect(radiation);
        wearMask();
        setItemSlot(HEAD, ItemStack.EMPTY);
        source.inventoryTick(level(), this, null);
        check(hasEffect(radiation), "helmet removed");
        setItemSlot(HEAD, gear("quantum_helmet", 1010000, 0));
        getItemBySlot(HEAD).inventoryTick(level(), this, HEAD);
        check(!hasEffect(radiation) && eu(getItemBySlot(HEAD)) == 0, "quantum cleansing cost");
        source.inventoryTick(level(), this, null);
        check(hasEffect(radiation), "empty helmet");
        removeEffect(radiation);
        mode = GameType.CREATIVE;
        source.inventoryTick(level(), this, null);
        check(hasEffect(radiation), "creative exposure marker");
        mode = GameType.SURVIVAL;
        removeEffect(radiation);
    }

    private void mask() {
        wearMask();
        for (String name : new String[]{"radiation", "electricity"}) {
            var type = ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.fromNamespaceAndPath("ic2", name));
            var damage = new DamageSource(level().registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(type));
            check(damage.getMsgId().equals("ic2."+name) && damage.is(DamageTypeTags.BYPASSES_ARMOR) == name.equals("radiation"),
                    "source " + name);
            check(getDamageAfterArmorAbsorb(damage, 4) == (name.equals("radiation") ? 4 : 0), "damage type " + name);
        }
        check(getDamageAfterArmorAbsorb(damageSources().lava(), 4) == 0 && hasEffect(MobEffects.FIRE_RESISTANCE),
                "lava immunity");
        check(getDamageAfterArmorAbsorb(damageSources().inWall(), 4) == 4 && getItemBySlot(HEAD).getDamageValue()==0,
                "suffocation bypass");
        check(getDamageAfterArmorAbsorb(damageSources().generic(), 10) == 10, "generic bypass");
        check(Math.abs(getDamageAfterArmorAbsorb(damageSources().cactus(), 10) - 8) < .001
                && getItemBySlot(HEAD).getDamageValue() == 4, "special wear 2 plus regular wear 2");
        var inv = getInventory();
        setAirSupply(100);
        var air = item("air_cell");
        air.setCount(2);
        var mask = getItemBySlot(HEAD);
        inv.setItem(0, air);
        mask.inventoryTick(level(), this, HEAD);
        check(getAirSupply() == 250 && air.getCount() == 1 && inv.countItem(item("fluid_cell").getItem()) == 1,
                "split air cell");
        for (int i=1; i<inv.getNonEquipmentItems().size(); i++) inv.setItem(i,new ItemStack(Items.STONE,64));
        setAirSupply(100);
        air.setCount(2);
        mask.inventoryTick(level(), this, HEAD);
        check(getAirSupply() == 100 && air.getCount() == 2, "no room for empty cells");
        air.setCount(1);
        mask.inventoryTick(level(), this, HEAD);
        check(getAirSupply() == 250 && inv.getItem(0).is(item("fluid_cell").getItem()), "in-place cell");
        setAirSupply(101);
        inv.setItem(0, item("air_bucket"));
        mask.inventoryTick(level(), this, HEAD);
        check(getAirSupply() == 101, "above refill threshold");
        setAirSupply(100);
        mask.inventoryTick(level(), this, HEAD);
        check(getAirSupply() == 250 && inv.getItem(0).is(Items.BUCKET), "air bucket");

        var cells = NativeCells.resolve();
        var gas = cells.read(item("air_cell")).fluid();
        var named = item("air_cell");
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Air reserve"));
        inv.setItem(0, item("air_cell"));
        inv.setItem(1, named);
        setAirSupply(100);
        mask.inventoryTick(level(), this, HEAD);
        check(getAirSupply() == 299 && inv.getItem(0).is(item("fluid_cell").getItem())
                && cells.read(inv.getItem(1)).amount() == 667
                && inv.getItem(1).getHoverName().getString().equals("Air reserve"), "partial refill or shell name");
        inv.setItem(0,cells.write(named,gas,DataComponentPatch.EMPTY,6));
        setAirSupply(100);
        mask.inventoryTick(level(), this, HEAD);
        check(getAirSupply() == 200 && cells.read(inv.getItem(0)).amount() == 6
                && inv.getItem(1).is(item("fluid_cell").getItem()), "minimum refill volume");
        inv.setItem(0,cells.write(named,gas,DataComponentPatch.EMPTY,7));
        setAirSupply(100);
        mask.inventoryTick(level(), this, HEAD);
        check(getAirSupply() == 101 && inv.getItem(0).is(item("fluid_cell").getItem()), "last breath");

        setItemSlot(CHEST, ItemStack.EMPTY);
        setItemSlot(HEAD, ItemStack.EMPTY);
        setItemSlot(LEGS, ItemStack.EMPTY);
        var boots = item("rubber_boots");
        setItemSlot(FEET, boots);
        check(getDamageAfterArmorAbsorb(damageSources().lava(), 4) > 0, "boots alone");
        int before = boots.getDamageValue();
        check(!causeFallDamage(10, 1, damageSources().fall()) && boots.getDamageValue() == before + 4, "rubber boots");
        setItemSlot(FEET,gear("nano_boots", 40000, 0));
        check(!causeFallDamage(10, 1, damageSources().fall()) && eu(getItemBySlot(FEET)) == 5000, "nano boots");
        setItemSlot(FEET,gear("quantum_boots", 40000, 0));
        check(!causeFallDamage(10, 1, damageSources().fall()) && eu(getItemBySlot(FEET)) == 40000, "quantum short fall");
        check(!causeFallDamage(12, 1, damageSources().fall()) && eu(getItemBySlot(FEET)) == 0, "quantum long fall");
    }

    private void armor() {
        for (String kind : new String[]{"nano", "quantum"}) {
            setItemSlot(HEAD, gear(kind+"_helmet",100000,0));
            setItemSlot(CHEST, gear(kind+"_chestplate",100000,0));
            setItemSlot(LEGS, gear(kind+"_leggings",100000,0));
            setItemSlot(FEET, gear(kind+"_boots",100000,0));
            check(getDamageAfterArmorAbsorb(damageSources().generic(),10)==10,kind+" generic");
            check(getDamageAfterArmorAbsorb(damageSources().fall(),10)==10,kind+" fall after event");
            boolean nano=kind.equals("nano");
            check(Math.abs(getDamageAfterArmorAbsorb(damageSources().cactus(),10)-(nano?1:0))<.00001,kind+" hit");
            int left=eu(getItemBySlot(HEAD))+eu(getItemBySlot(CHEST))+eu(getItemBySlot(LEGS))+eu(getItemBySlot(FEET));
            check(left==(nano ? 365000 : 240000),kind+" drain "+left);
        }
        setItemSlot(HEAD,ItemStack.EMPTY);
        setItemSlot(CHEST,gear("nano_chestplate",199,0));
        setItemSlot(LEGS,ItemStack.EMPTY);
        setItemSlot(FEET,ItemStack.EMPTY);
        check(getDamageAfterArmorAbsorb(damageSources().cactus(),4)==4 && eu(getItemBySlot(CHEST))==199,
                "below minimum charge");
        setItemSlot(CHEST,gear("nano_chestplate",200,0));
        check(getDamageAfterArmorAbsorb(damageSources().cactus(),4)==3 && eu(getItemBySlot(CHEST))==0,
                "minimum charge");
        System.out.println("IC2_ARMOR_PASS special absorption, bypass, EU rounding and depletion");
    }

    private static final net.minecraft.world.entity.EquipmentSlot[] SLOTS = {FEET,LEGS,CHEST,HEAD};
    private static final String[] PARTS = {"boots","leggings","chestplate","helmet"};

    private DamageSource source(String name) {
        var src = damageSources();
        return switch (name) {
            case "fall", "fallEvent" -> src.fall();
            case "fire" -> src.inFire();
            case "burning" -> src.onFire();
            case "drowning" -> src.drown();
            case "generic" -> src.generic();
            case "cactus" -> src.cactus();
            case "magic" -> src.magic();
            case "lava" -> src.lava();
            case "inWall" -> src.inWall();
            case "electricity", "radiation", "nuke" -> new DamageSource(level().registryAccess()
                    .lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE,
                            Identifier.fromNamespaceAndPath("ic2",name))));
            default -> throw new AssertionError(name);
        };
    }

    private static java.util.List<String> fixture(String file, int expected) throws Exception {
        try (var stream = EquipmentCombatProbe.class.getResourceAsStream(file)) {
            var rows = new String(stream.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).lines().skip(1).toList();
            check(rows.size() == expected, file+" row count");
            return rows;
        }
    }

    // The reference records ISpecialArmor.applyArmor before the vanilla material pass.
    // Matrix tests use complete player.attack calls with attributes equipped on both sides.
    private void replayArmor() throws Exception {
        for (String row : fixture("armor.tsv",1595)) {
            String[] field = row.split("\t");
            String[] initial = field[1].split(",");
            for (int i=0; i<SLOTS.length; i++) {
                int charge = Integer.parseInt(initial[initial.length==1 ? 0 : i]);
                setItemSlot(SLOTS[i], switch (field[0].charAt(i)) {
                    case '-' -> ItemStack.EMPTY;
                    case 'N' -> gear("nano_"+PARTS[i],charge,0);
                    case 'Q' -> gear("quantum_"+PARTS[i],charge,0);
                    case 'H' -> item((i==0?"rubber_":"hazmat_")+PARTS[i]);
                    default -> throw new AssertionError(row);
                });
            }
            DamageSource source = source(field[2]);
            float amount = Float.parseFloat(field[3]);
            float left = field[2].equals("fallEvent")
                    ? ic2.port.equipment.Hazmat.cushion(this, amount, source) ? 0 : amount
                    : ic2.port.equipment.Wearables.absorb(this, source, amount);
            check(Math.abs(left-Math.max(0,Float.parseFloat(field[4]))) < .00001, row+" remaining="+left);
            for (int i=0; i<SLOTS.length; i++) {
                var stack = getItemBySlot(SLOTS[i]);
                int cost = switch (field[0].charAt(i)) {
                    case '-' -> 0;
                    case 'H' -> stack.getDamageValue();
                    default -> Integer.parseInt(initial[initial.length==1 ? 0 : i])-eu(stack);
                };
                check(cost==Integer.parseInt(field[i+5]), row+" "+PARTS[i]+" cost="+cost);
            }
        }
        System.out.println("IC2_ARMOR_REFERENCE_PASS 1595 hits and fall events");
    }

    // The isolated fixture has no network connection. Key transmission is tested in EquipmentProbe.
    @Override public void sendOverlayMessage(Component text) {}

    private void replayGear() throws Exception {
        var state = ic2.port.equipment.Controls.class.getDeclaredMethod("state",ServerPlayer.class);
        state.setAccessible(true);
        Object controls = state.invoke(null,this);
        var keys = controls.getClass().getDeclaredField("keys");
        keys.setAccessible(true);
        for (String row : fixture("wearables.tsv",504)) {
            String[] field = row.split("\t");
            String action = field[2];
            boolean helmet = action.equals("helmet"), flight = action.equals("fly");
            var slot = helmet ? HEAD : flight ? CHEST : MAINHAND;
            if (field[6].equals("0")) {
                for (var part : SLOTS) setItemSlot(part,ItemStack.EMPTY);
                setItemSlot(MAINHAND,ItemStack.EMPTY);
                mode = field[5].equals("1") ? GameType.CREATIVE : GameType.SURVIVAL;
                if (!field[1].equals("-")) setItemSlot(CHEST,gear(field[1],Integer.parseInt(field[4]),0));
                ItemStack stack = gear(field[0],Integer.parseInt(field[3]),0);
                if (field[0].equals("nano_chestplate"))
                    CustomData.update(DataComponents.CUSTOM_DATA,stack,tag->tag.putBoolean("hasIC2Jetpack",true));
                setItemSlot(slot,stack);
            }
            var stack = getItemBySlot(slot);
            keys.setInt(controls,Integer.parseInt(field[7]));
            setOnGround(field[8].equals("1"));
            setDeltaMovement(0,0,0);
            switch (action) {
                case "idle" -> {
                    for (int t=0;t<10;t++) {
                        getItemBySlot(CHEST).inventoryTick(level(),this,CHEST);
                        stack.inventoryTick(level(),this,MAINHAND);
                    }
                }
                case "rightClick" -> stack.use(level(),this,InteractionHand.MAIN_HAND);
                case "mine" -> stack.mineBlock(level(),Blocks.STONE.defaultBlockState(),POS,this);
                case "helmet" -> stack.inventoryTick(level(),this,HEAD);
                case "fly" -> ic2.port.equipment.JetpackAttachment.tick(this);
                default -> throw new AssertionError(row);
            }
            int expected = Integer.parseInt(field[9]);
            check(eu(stack) == expected, row+" eu="+eu(stack));
            if (!field[1].equals("-")) check(eu(getItemBySlot(CHEST)) == Integer.parseInt(field[10]),
                    row+" pack="+eu(getItemBySlot(CHEST)));
            if (helmet || flight) {
                var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
                var key = flight ? "hoverMode" : field[0].equals("nightvision_goggles") ? "active" : "Nightvision";
                check(data.getBooleanOr(key,false)==field[11].equals("1")
                        && data.getIntOr("HudMode",0)==Integer.parseInt(field[12])
                        && data.getIntOr("toggleTimer",0)==Integer.parseInt(field[13]), row+" data="+data);
                check(Math.abs(getDeltaMovement().y-Double.parseDouble(field[14]))<1e-7,
                        row+" vy="+getDeltaMovement().y);
            }
        }
        keys.setInt(controls,0);
        System.out.println("IC2_GEAR_REFERENCE_PASS 504 tool, helmet, key and flight states");
    }

    private void replayLifeSupport() throws Exception {
        var inv=getInventory();
        var cells=NativeCells.resolve();
        var gas=cells.read(item("air_cell")).fluid();
        var cans=item("filled_tin_can").getItem();
        var tins=item("tin_can").getItem();
        for (String row : fixture("life-support.tsv",134)) {
            var f=row.split("\t");
            int[] data=new int[f.length];
            for(int i=1;i<data.length;i++) data[i]=Integer.parseInt(f[i]);
            for(int i=0;i<inv.getNonEquipmentItems().size();i++)
                inv.setItem(i,data[5]==1?ItemStack.EMPTY:new ItemStack(Items.STONE,64));
            if(data[4]>0) inv.setItem(0,new ItemStack(cans,data[4]));
            for(int i=0;i<2;i++) if(data[6+i]>0) {
                var cell=cells.write(item("air_cell"),gas,DataComponentPatch.EMPTY,data[6+i]);
                cell.setCount(i==0?data[8]:1);
                inv.setItem(i,cell);
            }
            setAirSupply(data[1]);
            getFoodData().setFoodLevel(data[3]);
            var cap=f[0].equals("Q")?gear("quantum_helmet",data[2],0):item("hazmat_helmet");
            setItemSlot(HEAD,cap);
            cap.inventoryTick(level(),this,HEAD);
            check(getAirSupply()==data[9] && eu(cap)==data[10] && getFoodData().getFoodLevel()==data[11],
                    row+" life support "+getAirSupply()+" "+eu(cap)+" "+getFoodData().getFoodLevel());
            check(inv.countItem(cans)==data[12] && inv.countItem(tins)==data[13] && inv.countItem(cells.empty())==data[14],
                    row+" containers "+inv.countItem(cans)+" "+inv.countItem(tins)+" "+inv.countItem(cells.empty()));
            int gasLeft=0;
            for(int i=0;i<inv.getNonEquipmentItems().size();i++) {
                var stack=inv.getItem(i);
                var state=cells.read(stack);
                int mb=state==null?0:state.amount();
                if(i<2) check(mb==data[15+i],row+" slot "+i+" mb="+mb);
                gasLeft+=mb*stack.getCount();
            }
            check(gasLeft==data[17],row+" gas left "+gasLeft);
        }
        getFoodData().setFoodLevel(20);
        setAirSupply(300);
        for(var effect : java.util.List.of(MobEffects.POISON,MobEffects.WITHER)) {
            int cost=effect.equals(MobEffects.POISON)?20_000:50_000;
            addEffect(new MobEffectInstance(effect,100,1));
            var cap=gear("quantum_helmet",cost-1,0);
            setItemSlot(HEAD,cap);
            cap.inventoryTick(level(),this,HEAD);
            check(hasEffect(effect) && eu(cap)==cost-1,"undercharged helmet "+effect);
            cap=gear("quantum_helmet",cost,0);
            setItemSlot(HEAD,cap);
            cap.inventoryTick(level(),this,HEAD);
            check(!hasEffect(effect) && eu(cap)==0,"incorrect cure price "+effect);
        }
        System.out.println("IC2_LIFE_SUPPORT_PASS 134 air, food, cans and residual gas records, poison and wither");
    }

    private static ItemStack fitted() {
        ItemStack host = new ItemStack(Items.DIAMOND_CHESTPLATE);
        host.setDamageValue(12);
        host.set(DataComponents.CUSTOM_NAME,Component.literal("Flight suit"));
        CustomData.update(DataComponents.CUSTOM_DATA,host,tag->{
            tag.putBoolean("hasIC2Jetpack",true);
            tag.putInt("ic2Charge",14237);
            tag.putBoolean("hoverMode",true);
            tag.putInt("owner",51);
        });
        return host;
    }

    private void attachmentLifecycle() {
        var original = fitted();
        setItemSlot(CHEST,original.copy());
        setItemSlot(HEAD,gear("nano_helmet",23333,1));
        setItemSlot(OFFHAND,gear("diamond_drill",20400,0));
        var output = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
                net.minecraft.util.ProblemReporter.DISCARDING, level().registryAccess());
        saveWithoutId(output);
        var saved = output.buildResult();
        var loaded = new EquipmentCombatProbe(level(),"WornSaved");
        loaded.load(net.minecraft.world.level.storage.TagValueInput.create(
                net.minecraft.util.ProblemReporter.DISCARDING,level().registryAccess(),saved));
        for (var slot : new net.minecraft.world.entity.EquipmentSlot[]{HEAD,CHEST,OFFHAND})
            check(ItemStack.matches(getItemBySlot(slot),loaded.getItemBySlot(slot)), "equipment save/load "+slot);
        setItemSlot(HEAD,ItemStack.EMPTY);
        setItemSlot(OFFHAND,ItemStack.EMPTY);

        var rules = level().getGameRules();
        var keep = net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY;
        boolean previous = rules.get(keep);
        var area = getBoundingBox().inflate(2);
        var existing = level().getEntitiesOfClass(ItemEntity.class,area);
        try {
            rules.set(keep,true,level().getServer());
            dropEquipment(level());
            check(ItemStack.matches(original,getItemBySlot(CHEST)), "keepInventory lost an attached jetpack");
            check(level().getEntitiesOfClass(ItemEntity.class,area).equals(existing),"keepInventory created a duplicate");
            rules.set(keep,false,level().getServer());
            dropEquipment(level());
            var drops = level().getEntitiesOfClass(ItemEntity.class,area,item->!existing.contains(item));
            check(drops.size()==1 && ItemStack.matches(drops.getFirst().getItem(),original)
                    && getItemBySlot(CHEST).isEmpty(),"death did not drop exactly one intact attachment");
            drops.getFirst().discard();
            var broken = fitted();
            broken.setDamageValue(broken.getMaxDamage()-1);
            var callback = broken.copy();
            callback.setDamageValue(callback.getMaxDamage());
            setItemSlot(CHEST,broken);
            getDamageAfterArmorAbsorb(damageSources().cactus(),4);
            var recovered = getItemBySlot(CHEST);
            var jetpack = item("jetpack_electric").getItem();
            check(recovered.is(jetpack) && eu(recovered)==14237 && !recovered.has(DataComponents.CUSTOM_NAME),
                    "breakage did not recover the mounted pack and its charge "+recovered);
            onEquippedItemBroken(callback,CHEST);
            check(getInventory().countItem(jetpack)==1 && level().getEntitiesOfClass(ItemEntity.class,area).equals(existing),
                    "repeated break notification duplicated the jetpack");
            dropEquipment(level());
            drops = level().getEntitiesOfClass(ItemEntity.class,area,item->!existing.contains(item));
            check(drops.size()==1 && drops.getFirst().getItem().is(jetpack) && eu(drops.getFirst().getItem())==14237
                    && getItemBySlot(CHEST).isEmpty(),"broken armour and death gave more than one pack");
        } finally {
            rules.set(keep,previous,level().getServer());
            level().getEntitiesOfClass(ItemEntity.class,area,item->!existing.contains(item)).forEach(Entity::discard);
        }
        System.out.println("IC2_ATTACHMENT_LIFECYCLE_PASS save/reload, keepInventory, intact drop, break and repeated notification");
    }

    private record Attack(double damage, double speed) {
        @Override public String toString() { return damage + "/" + speed; }
    }

    // Run LivingEntity's removal and addition of slot modifiers, without broadcasting
    // equipment packets for an unconnected test player. Keep copies like vanilla does:
    // inventoryTick can change the components of the equipped stack in place.
    private Attack readAttack(java.util.Map<EquipmentSlot, ItemStack> previous) {
        var changed = collectEquipmentChanges(previous);
        if (changed != null) changed.forEach((slot, stack) -> previous.put(slot, stack.copy()));
        return new Attack(getAttributeValue(Attributes.ATTACK_DAMAGE), getAttributeValue(Attributes.ATTACK_SPEED));
    }

    private static final Attack BARE = new Attack(1, 4);

    private void checkTool(String id, int charge, int mode, Attack initial, Attack expected) {
        var previous = new java.util.EnumMap<EquipmentSlot, ItemStack>(EquipmentSlot.class);
        for (var slot : EquipmentSlot.VALUES) previous.put(slot, ItemStack.EMPTY);
        var stack = charge == 0 && mode == 0 ? item(id) : gear(id, charge, mode);
        setItemSlot(MAINHAND, stack);
        Attack before = readAttack(previous);
        stack.inventoryTick(level(), this, MAINHAND);
        Attack after = readAttack(previous);
        setItemSlot(MAINHAND, ItemStack.EMPTY);
        Attack removed = readAttack(previous);
        String sample = id + " eu=" + charge + " mode=" + mode + " before=" + before
                + " after=" + after + " removed=" + removed;
        System.out.println("IC2_TOOL_ATTACK " + sample);
        if (initial != null) check(initial.equals(before), sample + " expected initial " + initial);
        check(expected.equals(after), sample + " expected equipped " + expected);
        check(BARE.equals(removed), sample + " retained a modifier");
    }

    private void weaponThreshold(String id, int limit, Attack low, Attack high) {
        var previous = new java.util.EnumMap<EquipmentSlot, ItemStack>(EquipmentSlot.class);
        for (var slot : EquipmentSlot.VALUES) previous.put(slot, ItemStack.EMPTY);
        var stack = gear(id, 0, id.equals("nano_saber") ? 1 : 0);
        setItemSlot(MAINHAND, stack);
        check(EnergizedItem.addCraftingCharge(stack,limit - 1) == limit - 1
                && low.equals(readAttack(previous)), id + " below threshold");
        check(EnergizedItem.addCraftingCharge(stack,1) == 1
                && high.equals(readAttack(previous)), id + " exact threshold");
        check(EnergizedItem.consume(stack,1) && low.equals(readAttack(previous))
                && eu(stack) == limit - 1, id + " after discharge");
        setItemSlot(MAINHAND, ItemStack.EMPTY);
        check(BARE.equals(readAttack(previous)), id + " unequipped after discharge");
    }

    private void toolAttacks() {
        check(BARE.equals(new Attack(getAttributeValue(Attributes.ATTACK_DAMAGE),
                getAttributeValue(Attributes.ATTACK_SPEED))), "unexpected unarmed attack");
        for (int eu : new int[]{0, 1000}) {
            var standard = new Attack(5, 1);
            var upgraded = new Attack(6, 1);
            for (var id : new String[]{"drill", "electric_hoe", "electric_treetap", "mining_laser", "wind_meter"})
                checkTool(id, eu, 0, standard, standard);
            for (var id : new String[]{"diamond_drill", "iridium_drill"})
                checkTool(id, eu, 0, upgraded, upgraded);
            for (var id : new String[]{"electric_wrench", "scanner", "obscurator"})
                checkTool(id, eu, 0, BARE, BARE);
            checkTool("nano_saber", eu, 0, null, standard);
            checkTool("chainsaw", eu, 0, null, eu == 0 ? BARE : new Attack(10, 1));
        }
        checkTool("nano_saber", 1000, 1, null, new Attack(21, 1));
        var manual = new Attack(3, 4);
        for (var id : new String[]{"wrench_new", "crowbar"}) checkTool(id, 0, 0, manual, manual);
        weaponThreshold("chainsaw", 100, BARE, new Attack(10, 1));
        weaponThreshold("nano_saber", 400, new Attack(5, 1), new Attack(21, 1));
        System.out.println("IC2_TOOL_ATTACK_THRESHOLDS 99/100/99 and 399/400/399 EU");
        System.out.println("IC2_TOOL_ATTACK_PASS 27 MAINHAND cases before and after inventoryTick, then unequip");
    }

    private void drillSpeed() {
        var stone = Blocks.STONE.defaultBlockState();
        var waterPos = BlockPos.containing(getX(), getEyeY(), getZ());
        var before = level().getBlockState(waterPos);
        check(before.isAir(),"occupied drill test position");
        try {
            for (String name : new String[]{"drill","diamond_drill","iridium_drill","pickaxe"}) {
                boolean standard = name.equals("pickaxe");
                setItemSlot(MAINHAND,standard ? new ItemStack(Items.DIAMOND_PICKAXE) : gear(name,1200,0));
                setOnGround(true);
                float standing=getDestroySpeed(stone);
                setOnGround(false);
                float flying=getDestroySpeed(stone);
                check(standing>1 && Math.abs(standing-(standard?5:1)*flying)<.0001,name+" mining "+standing+" vs "+flying);
                level().setBlockAndUpdate(waterPos,Blocks.WATER.defaultBlockState());
                updateFluidInteraction();
                check(isEyeInFluid(net.minecraft.tags.FluidTags.WATER),"drill test requires immersion");
                float wet=getDestroySpeed(stone);
                check(Math.abs(standing-(standard?25:1)*wet)<.0001,name+" underwater "+standing+" vs "+wet);
                level().setBlockAndUpdate(waterPos,before);
                updateFluidInteraction();
            }
        } finally {
            level().setBlockAndUpdate(waterPos,before);
        }
        System.out.println("IC2_DRILL_SPEED_PASS airborne and submerged with vanilla control");
    }

    static void verify(ServerLevel level) {
        new EquipmentCombatProbe(level, "ToolAttack").toolAttacks();
        try {
            new EquipmentCombatProbe(level, "ArmorReplay").replayArmor();
            new EquipmentCombatProbe(level, "WearReplay").replayGear();
            new EquipmentCombatProbe(level, "LifeSupport").replayLifeSupport();
            new EquipmentCombatProbe(level, "DrillSpeed").drillSpeed();
            new EquipmentCombatProbe(level, "ArmorLife").attachmentLifecycle();
        } catch (Exception ex) {
            throw new AssertionError("Legacy armour replay", ex);
        }
        var player = new EquipmentCombatProbe(level, "CombatTester");
        player.combat();
        player.shearing();
        new EquipmentCombatProbe(level, "ExposureTester").exposure();
        new EquipmentCombatProbe(level, "MaskTester").mask();
        new EquipmentCombatProbe(level, "ArmorTester").armor();
        System.out.println("IC2_HAZMAT_PASS 23 item types, exposure, stacks, containment, cleansing, air, lava and falls");
        System.out.println("IC2_EQUIPMENT_COMBAT_PASS nano, quantum, friendly fire, creative, saw loot and sheep");
    }
}
