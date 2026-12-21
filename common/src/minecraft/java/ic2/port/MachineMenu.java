package ic2.port;

import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import ic2.port.energy.EnergizedItem;
import ic2.port.logic.Machine;
import ic2.port.transport.TankItem;
import ic2.port.logic.MachineProcessor;
import ic2.port.processing.ProcessorEntity;
import ic2.port.logic.MachineLayout;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ArmorSlot;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public final class MachineMenu extends AbstractContainerMenu {
    public static RegistrySupplier<MenuType<MachineMenu>> type;
    public static final int INPUT_ID = 13, INPUT_VOLUME = 14, OUTPUT_ID = 15, OUTPUT_VOLUME = 16;
    public static final int XP = 17, WORK_HEAT = 18, CUTTING = 19, FIELDS = 20;
    public final MachineLayout layout;
    public final String name;
    private final Container inventory;
    private final ContainerData data;
    private final List<Integer> targets;
    private final int firstArmor, firstPlayer, firstMachine;
    private final Machine prediction;

    static void register() {
        var menus = DeferredRegister.create("ic2", Registries.MENU);
        type = menus.register("machine", () -> MenuRegistry.ofExtended(
                (id, inv, name) -> new MachineMenu(id, inv, name,
                        new SimpleContainer(MachineLayout.SIZE), new SimpleContainerData(FIELDS * 2)),
                ByteBufCodecs.STRING_UTF8));
        menus.register();
    }

    public MachineMenu(int id, Inventory player, String layoutName, Container inventory, ContainerData data) {
        super(type.get(), id);
        this.name = switch (layoutName) {
            case MachineLayout.BLAST_RECOVERY -> "blast_furnace";
            case MachineLayout.COMPRESSOR_RECOVERY -> "compressor";
            default -> layoutName;
        };
        this.layout = MachineLayout.of(layoutName);
        this.inventory = inventory;
        this.data = data;
        targets = layout.machineTargets();
        boolean processor = MachineProcessor.supports(name);
        prediction = inventory instanceof MachineEntity || processor ? null : new Machine(name);
        inventory.startOpen(player.player);
        boolean playerFirst = MachineLayout.playerFirst(name);
        firstPlayer = playerFirst ? 0 : layout.cells().size() + layout.armorSlots();
        firstArmor = playerFirst ? 36 : layout.cells().size();
        firstMachine = playerFirst ? 36 + layout.armorSlots() : 0;
        if (playerFirst) addStandardInventorySlots(player, layout.inventoryX(), layout.inventoryY());
        if (layout.armorSlots() == 4) {
            // These are real player equipment slots. Never copy worn armour to the block inventory.
            addSlot(new ArmorSlot(player,player.player,EquipmentSlot.FEET,36,8,84,InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS));
            addSlot(new ArmorSlot(player,player.player,EquipmentSlot.LEGS,37,26,84,InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS));
            addSlot(new ArmorSlot(player,player.player,EquipmentSlot.CHEST,38,44,84,InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE));
            addSlot(new ArmorSlot(player,player.player,EquipmentSlot.HEAD,39,62,84,InventoryMenu.EMPTY_ARMOR_SLOT_HELMET));
        }
        for (var cell : layout.cells()) {
            addSlot(new Slot(inventory, cell.slot(), cell.x(), cell.y(), Slot.Section.CONTAINER) {
                @Override public boolean mayPlace(ItemStack stack) {
                    if (cell.output()) return false;
                    if (processor && inventory instanceof SimpleContainer)
                        return ProcessorEntity.accepts(name,value(8),TankItem.fluid(value(INPUT_ID)),
                                cell.slot(),stack,inventory);
                    if (prediction == null) return inventory.canPlaceItem(cell.slot(), stack);
                    if (value(11) != 0) return false;
                    if (name.equals("metal_former")) prediction.restoreExtras(Math.clamp(value(5),0,2),0,0);
                    if (prediction.canner() != null) {
                        prediction.restoreExtras(Math.clamp(value(5),0,3),0,0);
                        String fluid = TankItem.fluid(value(INPUT_ID));
                        // A different mod's fluid may not have a client sprite or a cell mapping.
                        if ((fluid.isEmpty() || fluid.equals("?")) && value(INPUT_VOLUME) > 0) fluid = "ic2:unknown";
                        prediction.canner().restore(fluid.equals("?") ? "" : fluid,fluid.isEmpty() || fluid.equals("?") ? 0 : 1,"",0);
                    }
                    return MachineEntity.accepts(prediction, value(8), cell.slot(), stack, inventory);
                }
                @Override public int getMaxStackSize() { return Math.min(cell.limit(),super.getMaxStackSize()); }
                @Override public int getMaxStackSize(ItemStack stack) {
                    if (cell.group().equals("cutterInputSlot")) return 1;
                    if (cell.slot() == 0 && name.equals("compressor") && MachineEntity.waterContainer(stack)) return 1;
                    return Math.min(cell.limit(),super.getMaxStackSize(stack));
                }
            });
        }
        if (!playerFirst) addStandardInventorySlots(player, layout.inventoryX(), layout.inventoryY());
        addDataSlots(data);
    }

    // Vanilla menu properties are signed shorts. Preserve full EU, HU, progress and capacity values.
    public int value(int key) { return (data.get(key*2) & 65535) | data.get(key*2+1) << 16; }
    public ItemStack machineStack(int index) { return inventory.getItem(index); }
    public List<String> compatibleUpgrades() {
        if (MachineProcessor.supports(name))
            return MachineProcessor.upgrades(name).stream().map(id -> id.substring("ic2:".length())).toList();
        var machine = prediction != null ? prediction : ((MachineEntity)inventory).machine;
        return machine.compatibleUpgrades().stream().map(id -> id.substring("ic2:".length())).toList();
    }
    @Override public boolean stillValid(Player player) { return inventory.stillValid(player); }
    @Override public void removed(Player player) { super.removed(player); inventory.stopOpen(player); }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (player.containerMenu != this || !stillValid(player) || player.isSpectator()
                || !(inventory instanceof MachineEntity entity) || value(11) != 0) return false;
        if (button != 0 && !name.equals("canner")) return false;
        switch (name) {
            case "canner" -> { if (!entity.cannerEvent(button)) return false; }
            case "iron_furnace", "electric_furnace" -> {
                if (!(player instanceof net.minecraft.server.level.ServerPlayer server)
                        || !entity.collectExperience(server)) return false;
            }
            case "metal_former" -> entity.cycleMode();
            case "batbox" -> entity.cycleStorageMode();
            default -> { return false; }
        }
        broadcastChanges();
        return true;
    }

    private void insertMachine(ItemStack stack) {
        // Prefer occupied valid sockets. Slot.safeInsert also checks mayPlace for partial stacks.
        // Never send a battery or an upgrade to the Recycler as scrap when its socket is full.
        for (boolean dedicated : new boolean[]{true,false}) {
            boolean accepted = false;
            for (boolean occupied : new boolean[]{true,false}) {
                for (int target : targets) {
                    var cell = layout.cells().get(target);
                    Slot slot = slots.get(firstMachine + target);
                    if (cell.dedicated() != dedicated || !slot.isActive() || slot.hasItem() != occupied
                            || !slot.mayPlace(stack)) continue;
                    accepted = true;
                    if (name.equals("batbox") && EnergizedItem.complete(stack, value(8), cell.slot() == 1)) continue;
                    slot.safeInsert(stack);
                    if (stack.isEmpty()) return;
                }
            }
            if (accepted) return;
        }
    }

    private void insertArmor(ItemStack stack) {
        for (int i = firstArmor; i < firstArmor + layout.armorSlots() && !stack.isEmpty(); i++) {
            var slot = slots.get(i);
            if (slot.isActive() && !slot.hasItem()) slot.safeInsert(stack);
        }
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (player.containerMenu != this || player.isSpectator() || !stillValid(player)
                || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot from = slots.get(index);
        if (!from.isActive() || !from.hasItem() || !from.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack saved = from.getItem().copy(), left = saved.copy();
        if (index >= firstMachine && index < firstMachine + layout.cells().size()) {
            insertArmor(left);
            if (!left.isEmpty()) moveItemStackTo(left, firstPlayer, firstPlayer + 36, true);
        } else {
            insertMachine(left);
            if (left.getCount() == saved.getCount()) {
                if (index >= firstArmor && index < firstArmor + layout.armorSlots()) moveItemStackTo(left,firstPlayer,firstPlayer+36,true);
                else insertArmor(left);
            }
        }
        int moved = saved.getCount() - left.getCount();
        if (moved <= 0) return ItemStack.EMPTY;
        from.setByPlayer(left.isEmpty() ? ItemStack.EMPTY : left, saved);
        from.onTake(player, saved.copyWithCount(moved));
        return saved;
    }
}
