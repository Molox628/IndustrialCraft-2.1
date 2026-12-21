package ic2probe;

import ic2.port.transport.AdvancedMenu;
import ic2.port.transport.TransportMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static ic2probe.InteractionProbe.click;
import static ic2probe.UXProbe.commands;
import static ic2probe.UXProbe.screenshot;
import static net.minecraft.world.InteractionHand.MAIN_HAND;

/** The commands supply a workspace and stock only. The module is edited and installed via normal input. */
final class AdvancedSurvey {
    private static final BlockPos FACE = new BlockPos(7, 78, 9);
    private static final String TIN = "ic2:tin_plate", COPPER = "ic2:copper_plate";
    private int step, delay, waiting;
    private boolean pull;
    private final boolean developer = System.getProperty("INDEV") != null;
    private ItemStack configured;

    private String name() { return pull ? "pulling" : "ejector"; }
    private String module() { return "ic2:advanced_" + name() + "_upgrade"; }

    private static boolean is(ItemStack stack, String id, int count) {
        return stack.getCount() == count && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(id);
    }

    private static int count(AbstractContainerMenu menu, int slots, String id) {
        int total = 0;
        for (int i = 0; i < slots; i++) {
            var stack = menu.getSlot(i).getItem();
            if (!stack.isEmpty() && is(stack, id, stack.getCount())) total += stack.getCount();
        }
        return total;
    }

    private static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    private static void slot(Minecraft mc, int index, int button) throws Exception {
        var target = mc.player.containerMenu.getSlot(index);
        click(mc, target.x + 8, target.y + 8, button, false);
    }

    private static void setFace(Minecraft mc) {
        var hit = new BlockHitResult(Vec3.atCenterOf(FACE).add(.5, 0, 0), Direction.EAST, FACE, false);
        mc.gameMode.useItemOn(mc.player, MAIN_HAND, hit);
    }

    private static void digit(Minecraft mc, int x, int digit) throws Exception {
        click(mc, x, 49, 0, false);
        if (!mc.gui.screen().charTyped(new CharacterEvent('0' + digit)))
            throw new IllegalStateException("Number rejected at x=" + x);
    }

    private void prepare(Minecraft mc) {
        var source = pull ? "9 78 8" : "8 78 8";
        commands(mc, "gamemode survival @a", "clear @a", "time set day", "weather clear",
                "fill 6 78 7 10 82 11 air", "fill 6 77 7 10 77 11 smooth_stone",
                "kill @e[type=item,x=5,y=77,z=6,dx=6,dy=6,dz=6]", "tp @a 8.5 78 10.5 180 0",
                "setblock 7 78 9 smooth_stone", "setblock 8 78 8 ic2:item_buffer_2", "setblock 9 78 8 chest",
                "item replace block " + source + " container.0 with " + COPPER + " 5",
                "item replace block " + source + " container.1 with " + TIN + " 7",
                "item replace entity @a inventory.0 with " + TIN + " 11",
                "item replace entity @a weapon.mainhand with " + module() + " 2");
    }

    boolean tick(Minecraft mc) throws Exception {
        if (delay-- > 0) return false;
        var menu = mc.player.containerMenu;
        var hand = mc.player.getMainHandItem();
        var tag = data(hand);
        var cursor = menu.getCarried();
        int hotbar = mc.player.getInventory().getSelectedSlot();
        if (++waiting > 80) throw new IllegalStateException(name() + " step " + step + " menu=" + menu
                + " hand=" + hand + " data=" + tag + " cursor=" + cursor + " #0=" + menu.getSlot(0).getItem()
                + " #9=" + menu.getSlot(9).getItem());
        if (step > 0 && step < 36 && !is(hand, module(), 2)) return false;
        if (step >= 5 && step <= 31 && (!(menu instanceof AdvancedMenu) || mc.gui.screen() == null)) return false;
        int pause = 6;
        switch (step) {
            case 0 -> { prepare(mc); pause = 24; }
            case 1 -> setFace(mc);
            case 2 -> {
                if (tag.getIntOr("dir", 0) != 6) return false;
                setFace(mc);
            }
            case 3 -> {
                if (tag.getIntOr("dir", 0) != 0) return false;
                setFace(mc);
            }
            case 4 -> {
                if (tag.getIntOr("dir", 0) != 6) return false;
                mc.gameMode.useItem(mc.player, MAIN_HAND);
            }
            case 5 -> {
                if (!is(menu.getSlot(9).getItem(), TIN, 11)) return false;
                slot(mc, 36 + hotbar, 0);
            }
            case 6 -> {
                if (!cursor.isEmpty()) return false;
                slot(mc, 9, 0);
            }
            case 7, 8, 12 -> {
                if (!is(cursor, TIN, 11) || menu.getSlot(9).hasItem()) return false;
                slot(mc, 0, step == 7 ? 0 : 1);
            }
            case 9, 13 -> {
                if (!is(cursor, TIN, 11) || !is(menu.getSlot(0).getItem(), TIN, 1)) return false;
                slot(mc, 9, 0);
            }
            case 10 -> {
                if (!cursor.isEmpty() || !is(menu.getSlot(9).getItem(), TIN, 11)) return false;
                slot(mc, 0, 1);
            }
            case 11 -> {
                if (menu.getSlot(0).hasItem() || !cursor.isEmpty()) return false;
                slot(mc, 9, 0);
            }
            case 14 -> {
                if (!cursor.isEmpty() || !is(menu.getSlot(9).getItem(), TIN, 11)) return false;
                click(mc, 30, 26, 0);
            }
            case 15 -> {
                if (!tag.getCompoundOrEmpty("metaSettings").getBooleanOr("active", false)) return false;
                click(mc, 30, 49, 0);
            }
            case 16 -> {
                if (!tag.getCompoundOrEmpty("energySettings").getBooleanOr("active", false)) return false;
                screenshot(mc, "advanced_" + name());
                if (developer && !pull) click(mc, 29, 70, 1);
                else step = 29;
            }
            case 17 -> {
                if (tag.getCompoundOrEmpty("nbtSettings").getIntOr("type", 0) != 2) return false;
                click(mc, 29, 70, 0);
            }
            case 18 -> {
                if (tag.getCompoundOrEmpty("nbtSettings").getIntOr("type", -1) != 0) return false;
                click(mc, 88, 50, 0);
            }
            case 19 -> {
                if (!is(menu.getSlot(36).getItem(), TIN, 1)) return false;
                screenshot(mc, "advanced_energy");
                click(mc, 30, 71, 0);
            }
            case 20 -> {
                if (!is(menu.getSlot(0).getItem(), TIN, 1)) return false;
                click(mc, 88, 28, 0);
            }
            case 21, 22 -> {
                if (!is(menu.getSlot(36).getItem(), TIN, 1)) return false;
                click(mc, 28, 32, 0);
            }
            case 23 -> digit(mc, 32, 7);
            case 24 -> digit(mc, 130, 9);
            case 25 -> {
                var range = tag.getCompoundOrEmpty("metaSettings");
                if (range.getIntOr("type", -1) != 3 || !range.getStringOr("normal", "").equals("7")
                        || !range.getStringOr("extra", "").equals("9")) return false;
                click(mc, 112, 50, 0);
            }
            case 26 -> {
                if (tag.getCompoundOrEmpty("metaSettings").getIntOr("extraComp", -1) != 0) return false;
                screenshot(mc, "advanced_range");
                click(mc, 30, 71, 0);
            }
            case 27, 28 -> {
                if (!is(menu.getSlot(0).getItem(), TIN, 1)) return false;
                click(mc, 30, 26, 0);
            }
            case 29 -> {
                var range = tag.getCompoundOrEmpty("metaSettings");
                if (!range.getBooleanOr("active", false) || range.getIntOr("type", 0) != 3) return false;
            }
            // Plates are not electric. An enabled EU rule correctly rejects them.
            case 30 -> click(mc, 30, 49, 0);
            case 31 -> {
                if (tag.getCompoundOrEmpty("energySettings").getBooleanOr("active", true)
                        || !is(menu.getSlot(0).getItem(), TIN, 1) || tag.getListOrEmpty("Items").size() != 1) return false;
                configured = hand.copy();
                mc.player.closeContainer();
            }
            case 32 -> {
                if (mc.gui.screen() != null || !ItemStack.matches(hand, configured)) return false;
                mc.gameMode.useItem(mc.player, MAIN_HAND);
            }
            case 33 -> {
                if (!(menu instanceof AdvancedMenu) || !is(menu.getSlot(0).getItem(), TIN, 1)
                        || !ItemStack.matches(hand, configured) || !cursor.isEmpty()) return false;
                mc.player.closeContainer();
            }
            case 34 -> UXProbe.open(mc, 8);
            case 35 -> {
                if (!(menu instanceof TransportMenu) || !ItemStack.matches(hand, configured)) return false;
                slot(mc, menu.slots.size() - 9 + hotbar, 0);
            }
            case 36 -> {
                if (!hand.isEmpty() || !ItemStack.matches(cursor, configured)) return false;
                slot(mc, 0, 0);
                pause = 26;
            }
            case 37 -> {
                if (!cursor.isEmpty() || !ItemStack.matches(menu.getSlot(0).getItem(), configured)
                        || count(menu, 13, TIN) != (pull ? 7 : 0) || count(menu, 13, COPPER) != (pull ? 0 : 5)
                        || !is(mc.player.getInventory().getItem(9), TIN, 11)) return false;
                screenshot(mc, "advanced_" + name() + "_installed");
                mc.player.closeContainer();
            }
            case 38 -> UXProbe.open(mc, 9);
            case 39 -> {
                if (!(menu instanceof ChestMenu) || count(menu, 27, TIN) != (pull ? 0 : 7)
                        || count(menu, 27, COPPER) != (pull ? 5 : 0) || !cursor.isEmpty()) return false;
                mc.player.closeContainer();
                System.out.println("IC2_ADVANCED_TRANSFER " + name() + " seven plates, retained five, cursor and sample intact");
                if (!pull) { pull = true; step = -1; }
            }
            case 40 -> { return mc.gui.screen() == null; }
            default -> throw new AssertionError(step);
        }
        System.out.println("IC2_ADVANCED_STEP " + name() + " " + step);
        delay = pause;
        waiting = 0;
        step++;
        return false;
    }
}
