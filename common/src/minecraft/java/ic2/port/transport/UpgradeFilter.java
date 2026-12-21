package ic2.port.transport;

import ic2.port.energy.EnergizedItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.component.CustomData;
import static ic2.port.transport.UpgradeRules.*;

/** Only server-owned stacks become samples. Never materialize filter entries as transferable inventory. */
final class UpgradeFilter implements Predicate<ItemStack> {
    static final int SLOTS = 9;
    private static final List<String> COLORS = List.of("black", "blue", "brown", "cyan", "gray", "green",
            "light_blue", "light_gray", "lime", "magenta", "orange", "pink", "purple", "red", "white", "yellow");
    private static final int SAMPLE_LIMIT = 8 * 1024;
    private static final List<String> VOLATILE = List.of("damage", "charge", "energy", "advDmg",
            "ic2Charge", "ic2Energy", "ic2StoredEu");
    private record Cached(CustomData tag, UpgradeFilter filter) {}
    private static final Map<ItemStack, Cached> CACHE = new WeakHashMap<>();

    final UpgradeRules rules;
    final List<ItemStack> samples;
    final boolean valid;

    private UpgradeFilter(UpgradeRules rules, List<ItemStack> samples, boolean valid) {
        this.rules = rules;
        this.samples = List.copyOf(samples);
        this.valid = valid;
    }

    static UpgradeFilter get(ItemStack upgrade, HolderLookup.Provider registry) {
        var data = upgrade.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        Cached cached = CACHE.get(upgrade);
        if (cached != null && cached.tag == data) return cached.filter;
        UpgradeFilter filter = decode(data.copyTag(), registry);
        CACHE.put(upgrade, new Cached(data, filter));
        return filter;
    }

    private static Rule readRule(CompoundTag tag, String key) {
        var n = tag.getCompoundOrEmpty(key);
        if (!n.getBooleanOr("active", false)) return Rule.OFF;
        Mode mode = Mode.values()[n.getIntOr("type", 1)];
        if (mode == Mode.IGNORED) throw new IllegalArgumentException("Enabled rule without a mode");
        if (mode == Mode.DIRECT) return Rule.OFF.withMode(mode);
        int normal = parseNumber(n.getStringOr("normal", ""));
        int extra = mode == Mode.RANGE ? parseNumber(n.getStringOr("extra", "")) : -1;
        if (normal < 0 || mode == Mode.RANGE && extra < 0) throw new IllegalArgumentException("Empty comparison");
        return new Rule(mode, normal, Operator.values()[n.getIntOr("normalComp", 0)],
                extra, Operator.values()[n.getIntOr("extraComp", 0)]);
    }

    static Rule enable(ItemStack stack, String key) {
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        var n = tag.getCompoundOrEmpty(key);
        if (n.getIntOr("type", 0) > Mode.DIRECT.ordinal()) {
            n.putBoolean("active", true);
            try {
                return readRule(tag, key);
            } catch (IllegalArgumentException | IndexOutOfBoundsException invalid) {
                // An inactive, malformed legacy setting has no usable comparison.
            }
        }
        return Rule.OFF.withMode(Mode.DIRECT);
    }

    private static CompoundTag writeRule(CompoundTag tag, String key, Rule value) {
        // The main page only toggles "active". Do not discard a saved comparison here.
        if (!value.active() && tag.getCompound(key).isPresent()) {
            var previous = tag.getCompoundOrEmpty(key);
            previous.putBoolean("active", false);
            return previous;
        }
        var n = new CompoundTag();
        Rule rule = value.saved();
        n.putBoolean("active", rule.active());
        n.putByte("type", (byte)rule.mode().ordinal());
        if (rule.numeric()) {
            n.putString("normal", Integer.toString(rule.normal()));
            n.putByte("normalComp", (byte)rule.normalComp().ordinal());
            if (rule.mode() == Mode.RANGE) {
                n.putString("extra", Integer.toString(rule.extra()));
                n.putByte("extraComp", (byte)rule.extraComp().ordinal());
            }
        }
        return n;
    }

    static void writeRules(CompoundTag tag, UpgradeRules rules) {
        tag.put("metaSettings", writeRule(tag, "metaSettings", rules.meta()));
        tag.put("energySettings", writeRule(tag, "energySettings", rules.energy()));
        var nbt = new CompoundTag();
        nbt.putBoolean("active", rules.nbt() != Nbt.IGNORED);
        nbt.putByte("type", (byte)rules.nbt().ordinal());
        tag.put("nbtSettings", nbt);
    }

    private static UpgradeFilter decode(CompoundTag data, HolderLookup.Provider registry) {
        var filters = new ArrayList<>(java.util.Collections.nCopies(SLOTS, ItemStack.EMPTY));
        try {
            var rules = new UpgradeRules(readRule(data, "metaSettings"), readRule(data, "energySettings"),
                    Nbt.values()[data.getCompoundOrEmpty("nbtSettings").getIntOr("type", 0)]);
            var entries = data.getListOrEmpty("Items");
            if (entries.size() > SLOTS) throw new IllegalArgumentException("Too many samples");
            var ops = registry.createSerializationContext(NbtOps.INSTANCE);
            for (var entry : entries) {
                var row = entry.asCompound().orElseThrow();
                int index = row.getIntOr("Slot", -1);
                if (row.sizeInBytes() > SAMPLE_LIMIT || !filters.get(index).isEmpty())
                    throw new IllegalArgumentException("Invalid sample");
                var sample = row.read(ItemStack.MAP_CODEC, ops).orElseThrow();
                if (sample.isEmpty()) throw new IllegalArgumentException("Empty sample");
                filters.set(index, sample.copyWithCount(1));
            }
            return new UpgradeFilter(rules, filters, true);
        } catch (RuntimeException invalid) {
            // A corrupted imported filter cannot silently turn into a wildcard.
            return new UpgradeFilter(EMPTY, java.util.Collections.nCopies(SLOTS, ItemStack.EMPTY), false);
        }
    }

    static ListTag encode(List<ItemStack> slots, HolderLookup.Provider registry) {
        ListTag entries = new ListTag();
        var ops = registry.createSerializationContext(NbtOps.INSTANCE);
        for (int i = 0; i < SLOTS; i++) {
            ItemStack sample = slots.get(i);
            if (sample.isEmpty()) continue;
            CompoundTag row = new CompoundTag();
            try {
                row.store(ItemStack.MAP_CODEC, ops, sample.copyWithCount(1));
            } catch (IllegalArgumentException | IllegalStateException invalid) {
                return null;
            }
            row.putByte("Slot", (byte)i);
            if (row.sizeInBytes() > SAMPLE_LIMIT) return null;
            entries.add(row);
        }
        return entries;
    }

    private static LegacyVariant variant(ItemStack stack) {
        String key = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        int meta = stack.getDamageValue();
        if (key.equals("ic2:wall")) {
            var state = stack.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY);
            meta = COLORS.indexOf(state.properties().getOrDefault("color", "white"));
        } else if (stack.getItem() instanceof ic2.api.energy.ElectricDevice device
                && !(stack.getItem() instanceof EnergizedItem && stack.getCount() > 1)
                && !key.equals("ic2:single_use_battery")) {
            meta = LegacyVariant.electricMetadata(EnergizedItem.charge(stack), device.capacity());
        }
        return LegacyVariant.of(key, meta);
    }
    private static int eu(ItemStack stack) {
        return EnergizedItem.device(stack) == null ? -1 : EnergizedItem.charge(stack);
    }

    private static CompoundTag tag(ItemStack stack, Nbt mode) {
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (mode == Nbt.FUZZY) VOLATILE.forEach(tag::remove);
        return tag;
    }

    private static boolean sameTag(ItemStack a, ItemStack b, LegacyVariant av, LegacyVariant bv, Nbt mode) {
        if (mode == Nbt.IGNORED) return true;
        if (!av.tag().equals(bv.tag()) || !tag(a, mode).equals(tag(b, mode))) return false;
        // Durability was metadata, not NBT. A battery's model index is derived from its charge.
        var ac = a.getComponentsPatch().forget(k -> k == DataComponents.CUSTOM_DATA || k == DataComponents.DAMAGE
                || k == DataComponents.BLOCK_STATE && av.family().equals("ic2:wall")
                || k == DataComponents.CUSTOM_MODEL_DATA && a.getItem() instanceof EnergizedItem);
        var bc = b.getComponentsPatch().forget(k -> k == DataComponents.CUSTOM_DATA || k == DataComponents.DAMAGE
                || k == DataComponents.BLOCK_STATE && av.family().equals("ic2:wall")
                || k == DataComponents.CUSTOM_MODEL_DATA && b.getItem() instanceof EnergizedItem);
        return ac.equals(bc);
    }

    /** Sorting-machine equality ignores wear and charge, but never loses identifying components. */
    static boolean sortingMatch(ItemStack stack, ItemStack filter) {
        if (stack.isEmpty() || filter.isEmpty() || stack.getItem() != filter.getItem()) return false;
        if (ItemStack.isSameItemSameComponents(stack,filter)) return true;
        if (!java.util.Objects.equals(stack.get(DataComponents.BLOCK_STATE),filter.get(DataComponents.BLOCK_STATE)))
            return false;
        return sameTag(stack,filter,variant(stack),variant(filter),Nbt.FUZZY);
    }

    @Override public boolean test(ItemStack candidate) {
        if (!valid || candidate.isEmpty()) return false;
        var item = variant(candidate);
        int energy = rules.energy().active() ? eu(candidate) : -1;
        if (!rules.permits(item.meta(), energy)) return false;
        boolean empty = true;
        for (var sample : samples) {
            if (sample.isEmpty()) continue;
            empty = false;
            var match = variant(sample);
            if (item.family().equals(match.family()) && rules.matches(item.meta(), energy, match.meta(),
                    rules.energy().mode() == Mode.DIRECT ? eu(sample) : -1)
                    && sameTag(candidate, sample, item, match, rules.nbt())) return true;
        }
        return empty && rules.withoutSamples();
    }
}
