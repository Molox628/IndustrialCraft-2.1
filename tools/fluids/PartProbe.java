package ic2test.cells;

import com.mojang.authlib.GameProfile;
import ic2.port.reactor.ReactorPart;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RepairItemRecipe;
import net.minecraft.world.level.GameType;

/** Try all three vanilla item-combining paths on actual IC2 stacks. */
final class PartProbe extends Player {
    private final List<String> failures = new ArrayList<>();
    private final ServerLevel world;
    private PartProbe(ServerLevel level) {
        super(level, new GameProfile(UUID.randomUUID(), "IC2Parts"));
        world = level;
    }
    @Override public GameType gameMode() { return GameType.SURVIVAL; }

    private ItemStack stack(String part) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("ic2", part)).orElseThrow());
    }
    private void test(ItemStack input, boolean allowed) {
        input.setDamageValue(input.getMaxDamage() - 2);
        var grid = CraftingInput.of(2, 1, List.of(input.copy(), input.copy()));
        if (RepairItemRecipe.INSTANCE.matches(grid, world) != allowed) failures.add(input+" crafting");
        var stone = new GrindstoneMenu(51,getInventory());
        var anvil = new AnvilMenu(52,getInventory());
        for (var menu : List.of(stone,anvil)) {
            menu.getSlot(0).set(input.copy());
            menu.getSlot(1).set(input.copy());
            if (menu.getSlot(2).hasItem() != allowed) failures.add(input+" "+menu.getClass().getSimpleName()
                    +" result "+menu.getSlot(2).getItem().getDamageValue());
            if (!ItemStack.matches(input, menu.getSlot(0).getItem()) || !ItemStack.matches(input, menu.getSlot(1).getItem()))
                failures.add(input+" changed during preview");
        }
    }

    private void indicators(ReactorPart p) {
        var sample = stack(p.id());
        boolean progress = p.kind == ReactorPart.Kind.BREEDER;
        if (sample.isBarVisible() != (p.capacity > 0)) failures.add(p+" bar visibility");
        if (p.capacity == 0) return;
        if (sample.getBarWidth() != (progress?0:13)) failures.add(p+" bar direction");
        sample.setDamageValue(p.capacity / 2);
        if (sample.getBarWidth() != 7) failures.add(p+" bar width");
        var lines=sample.getTooltipLines(Item.TooltipContext.of(world), this, TooltipFlag.NORMAL).stream()
                .map(line -> line.getString()).toList();
        if (lines.stream().noneMatch(s -> s.endsWith(" "+(p.capacity/2)+"/"+p.capacity))) failures.add(p+" capacity "+lines);
        if ((p.kind == ReactorPart.Kind.VENT || p.kind == ReactorPart.Kind.CELL || p.kind == ReactorPart.Kind.EXCHANGER)
                && lines.size()<4) failures.add(p+" missing warning");
    }
    static void verify(ServerLevel world) {
        var user = new PartProbe(world);
        user.test(new ItemStack(Items.IRON_PICKAXE),true);
        user.test(user.stack("forge_hammer"),false);
        user.test(user.stack("cutter"),false);
        for (String id : List.of("rotor_wood","rotor_iron","rotor_bronze","rotor_steel","rotor_carbon"))
            user.test(user.stack(id),false);
        for (var p : ReactorPart.values()) if (p.capacity>0) user.test(user.stack(p.id()),false);
        for (var p : ReactorPart.values()) user.indicators(p);
        if (!user.failures.isEmpty()) throw new AssertionError(user.failures.size()+" errors "+user.failures.stream().limit(8).toList());
    }
}
