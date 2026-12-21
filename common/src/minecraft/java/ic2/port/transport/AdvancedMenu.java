package ic2.port.transport;

import dev.architectury.registry.menu.ExtendedMenuDataProvider;
import dev.architectury.registry.menu.MenuRegistry;
import java.util.ArrayList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import static ic2.port.transport.UpgradeRules.*;

/** Nine non-owning filter samples. The held module remains in its original hand for the entire session. */
public final class AdvancedMenu extends AbstractContainerMenu {
    static final int MAIN = 0, META = 1, ENERGY = 2;
    static final int META_TOGGLE = 0, ENERGY_TOGGLE = 1, NBT_NEXT = 2, NBT_PREV = 3,
            EDIT_META = 4, EDIT_ENERGY = 5, BACK = 6, MODE_NEXT = 7, MODE_PREV = 8,
            OP_NEXT = 9, OP_PREV = 10, OTHER_OP = 11;
    final int page;
    final boolean developer;
    private final Player owner;
    private final int locked;
    private final InteractionHand hand;
    private final ItemStack anchor; // server reference only
    private final SimpleContainer samples = new SimpleContainer(UpgradeFilter.SLOTS);
    private final SimpleContainerData fields = new SimpleContainerData(11);
    private UpgradeRules rules = EMPTY;

    static void open(ServerPlayer player, InteractionHand hand, int page) {
        var stack = player.getItemInHand(hand);
        boolean dev = AdvancedContent.developer();
        if (!(stack.getItem() instanceof UpgradeItem item) || !item.advanced || page != MAIN && !dev
                || player.isSpectator() || !player.isAlive()) return;
        int locked = hand == InteractionHand.OFF_HAND ? 40 : player.getInventory().getSelectedSlot();
        int extra = locked | (dev ? 64 : 0) | (page << 7);
        MenuRegistry.openExtendedMenu(player, new ExtendedMenuDataProvider<Integer>() {
            @Override public Integer getExtraData(ServerPlayer user) { return extra; }
            @Override public StreamCodec<? super RegistryFriendlyByteBuf, Integer> getExtraDataCodec() {
                return ByteBufCodecs.VAR_INT;
            }
            @Override public Component getDisplayName() { return stack.getHoverName(); }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player user) {
                return user == player && user.getItemInHand(hand) == stack ? new AdvancedMenu(id, inv, extra, stack) : null;
            }
        });
    }

    static AdvancedMenu client(int id, Inventory inventory, int extra) {
        return new AdvancedMenu(id, inventory, extra, null);
    }

    private AdvancedMenu(int id, Inventory inv, int extra, ItemStack anchor) {
        super(AdvancedContent.menu.get(), id);
        this.anchor = anchor;
        owner = inv.player;
        locked = extra & 63;
        hand = locked == 40 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        developer = (extra & 64) != 0;
        page = extra >>> 7;
        if (anchor != null) {
            UpgradeFilter filter = UpgradeFilter.get(anchor, owner.registryAccess());
            for (int i = 0; i < UpgradeFilter.SLOTS; i++) samples.setItem(i, filter.samples.get(i).copy());
            rules = filter.rules;
            fields.set(10, filter.valid ? 0 : 1);
            sync();
        }
        // In the value editor the player inventory precedes the sample row.
        if (page != MAIN) addStandardInventorySlots(inv, 8, 84);
        for (int i = 0; i < UpgradeFilter.SLOTS; i++) {
            int x = page == MAIN ? 98 + i % 3 * 18 : 8 + 18*i;
            int y = page == MAIN ? 21 + i / 3 * 18 : 8;
            addSlot(new Slot(samples, i, x, y, Slot.Section.CONTAINER) {
                @Override public boolean mayPickup(Player player) { return false; }
                @Override public boolean mayPlace(ItemStack stack) { return false; }
                @Override public int getMaxStackSize() { return 1; }
                @Override public ItemStack remove(int amount) { return ItemStack.EMPTY; }
            });
        }
        if (page == MAIN) addStandardInventorySlots(inv, 8, 84);
        addDataSlots(fields);
    }

    @Override protected Slot addSlot(Slot slot) {
        if (slot.container instanceof Inventory && slot.getContainerSlot() == locked) {
            return super.addSlot(new Slot(slot.container, locked, slot.x, slot.y, slot.getSection()) {
                @Override public boolean mayPickup(Player player) { return false; }
                @Override public boolean mayPlace(ItemStack stack) { return false; }
            });
        }
        return super.addSlot(slot);
    }

    private Rule current() { return page == META ? rules.meta() : rules.energy(); }
    private void sync() {
        fields.set(0, 1);
        fields.set(1, rules.meta().mode().ordinal());
        fields.set(2, rules.energy().mode().ordinal());
        fields.set(3, rules.nbt().ordinal());
        fields.set(4, current().normalComp().ordinal());
        fields.set(5, current().extraComp().ordinal());
        fields.set(6, current().normal() & 65535);
        fields.set(7, current().normal() >>> 16);
        fields.set(8, current().extra() & 65535);
        fields.set(9, current().extra() >>> 16);
    }
    boolean ready() { return fields.get(0) == 1; }
    boolean invalid() { return fields.get(10) != 0; }
    Mode mode(int field) { return Mode.values()[fields.get(field)]; }
    Nbt nbt() { return Nbt.values()[fields.get(3)]; }
    Operator operator(boolean second) { return Operator.values()[fields.get(second ? 5 : 4)]; }
    int number(boolean second) {
        int i = second ? 8 : 6;
        return fields.get(i) & 65535 | fields.get(i+1) << 16;
    }

    @Override public boolean stillValid(Player player) {
        if (owner != player || !player.isAlive() || player.isSpectator()) return false;
        if (anchor == null) return true;
        return !anchor.isEmpty() && player.getItemInHand(hand) == anchor && player.getInventory().getItem(locked) == anchor;
    }
    private boolean authorized(Player user) {
        return anchor != null && user.containerMenu == this && stillValid(user);
    }
    private boolean protectedSlot(Slot slot) {
        return slot.container == samples || slot.container instanceof Inventory && slot.getContainerSlot() == locked;
    }
    @Override public boolean canDragTo(Slot slot) { return !protectedSlot(slot) && super.canDragTo(slot); }
    @Override public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return !protectedSlot(slot) && super.canTakeItemForPickAll(stack, slot);
    }
    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

    @Override public void clicked(int index, int button, ContainerInput action, Player player) {
        if (player.containerMenu != this || !stillValid(player) || index >= slots.size() || index < -1 && index != -999
                || action == ContainerInput.SWAP && button == locked) return;
        if (index >= 0 && slots.get(index).container == samples) {
            if (action == ContainerInput.PICKUP && (button == 0 || button == 1) && authorized(player))
                setSample(slots.get(index).getContainerSlot(), getCarried());
            return;
        }
        if (index >= 0 && protectedSlot(slots.get(index))) return;
        super.clicked(index, button, action, player);
    }

    private void setSample(int index, ItemStack carried) {
        // The cursor and the actual player inventory never change during this operation.
        if (carried == anchor || carried.getItem() instanceof UpgradeItem item && item.advanced
                && carried.has(DataComponents.CUSTOM_DATA)) return;
        // A matching hologram already occupies its single unit, even if charge or wear differs.
        if (UpgradeFilter.sortingMatch(samples.getItem(index), carried)) return;
        var proposed = new ArrayList<>(samples.getItems());
        proposed.set(index, carried.isEmpty() ? ItemStack.EMPTY : carried.copyWithCount(1));
        var encoded = UpgradeFilter.encode(proposed, owner.registryAccess());
        if (encoded == null) {
            owner.sendOverlayMessage(Component.translatable("gui.ic2.upgrade.invalid"));
            return;
        }
        CustomData.update(DataComponents.CUSTOM_DATA, anchor, tag -> {
            if (encoded.isEmpty()) tag.remove("Items");
            else tag.put("Items", encoded);
            if (invalid()) UpgradeFilter.writeRules(tag, rules);
        });
        samples.setItem(index, proposed.get(index));
        changed();
    }

    private void changed() {
        fields.set(10, 0);
        owner.getInventory().setChanged();
        sync();
        broadcastChanges();
    }

    private void store(UpgradeRules replacement) {
        rules = replacement;
        CustomData.update(DataComponents.CUSTOM_DATA, anchor, tag -> {
            if (invalid()) tag.remove("Items");
            UpgradeFilter.writeRules(tag, rules);
        });
        changed();
    }

    private void changeRule(Rule rule) {
        store(page == META ? new UpgradeRules(rule, rules.energy(), rules.nbt())
                : new UpgradeRules(rules.meta(), rule, rules.nbt()));
    }

    void edit(ServerPlayer player, boolean second, int value) {
        if (!authorized(player) || !developer || page == MAIN || !current().numeric()
                || value < -1 || second && current().mode() != Mode.RANGE) return;
        changeRule(current().withNumber(second, value));
    }

    private Rule toggle(String key, Rule rule) {
        return rule.active() ? Rule.OFF : UpgradeFilter.enable(anchor, key);
    }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (!authorized(player) || !(player instanceof ServerPlayer server)) return false;
        if (page == MAIN && button == META_TOGGLE) {
            store(new UpgradeRules(toggle("metaSettings", rules.meta()), rules.energy(), rules.nbt()));
        } else if (page == MAIN && button == ENERGY_TOGGLE) {
            store(new UpgradeRules(rules.meta(), toggle("energySettings", rules.energy()), rules.nbt()));
        } else if (!developer) return false;
        else if (page == MAIN) {
            if (button == EDIT_META || button == EDIT_ENERGY) {
                if (!getCarried().isEmpty()) return false;
                open(server, hand, button == EDIT_META ? META : ENERGY);
            } else if (button == NBT_NEXT || button == NBT_PREV) {
                int index = Math.floorMod(rules.nbt().ordinal() + (button == NBT_NEXT ? 1 : -1), 3);
                store(new UpgradeRules(rules.meta(), rules.energy(), Nbt.values()[index]));
            } else return false;
        } else if (button == BACK) {
            if (!getCarried().isEmpty()) return false;
            open(server, hand, MAIN);
        } else if (button == MODE_NEXT || button == MODE_PREV) {
            int index = Math.floorMod(current().mode().ordinal() + (button == MODE_NEXT ? 1 : -1), 4);
            changeRule(current().withMode(Mode.values()[index]));
        } else if (button == OP_NEXT || button == OP_PREV) {
            if (!current().numeric()) return false;
            int index = Math.floorMod(current().normalComp().ordinal() + (button == OP_NEXT ? 1 : -1), 4);
            changeRule(current().withOperator(Operator.values()[index]));
        } else if (button == OTHER_OP && current().mode() == Mode.RANGE) {
            changeRule(current().flipExtra());
        } else return false;
        return true;
    }
}
