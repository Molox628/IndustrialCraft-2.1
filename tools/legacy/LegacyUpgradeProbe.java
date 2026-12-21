package ic2.legacy;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;

/** An actual IC2 item buffer and six vanilla inventories in a disposable Forge world. */
@Mod(modid="ic2_upgrade_probe", name="IC2 upgrade order", version="1", dependencies="required-after:ic2",
        acceptableRemoteVersions="*", serverSideOnly=true)
public final class LegacyUpgradeProbe {
    private static Object call(Object receiver, String name, Object... args) throws Exception {
        Class<?> type = receiver instanceof Class ? (Class<?>)receiver : receiver.getClass();
        for (Method method : type.getMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != args.length) continue;
            try { return method.invoke(receiver, args); }
            catch (IllegalArgumentException ignored) { }
        }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }

    private static void put(Object inventory, int slot, Object stack, int count) throws Exception {
        Object copy = call(stack, "func_77946_l");
        call(copy, "func_190920_e", count);
        call(inventory, "func_70299_a", slot, copy);
    }

    private static int count(Object inventory) throws Exception {
        return (Integer)call(call(inventory, "func_70301_a", 0), "func_190916_E");
    }

    @Mod.EventHandler public void started(FMLServerStartedEvent event) throws Exception {
        if (!Files.isRegularFile(Paths.get("crafting.scratch"))) throw new AssertionError("External world");
        Object world = call(Class.forName("net.minecraftforge.common.DimensionManager"), "getWorld", 0);
        Object center = Class.forName("net.minecraft.util.math.BlockPos")
                .getConstructor(int.class, int.class, int.class).newInstance(8, 128, 8);
        Object[] directions = Class.forName("net.minecraft.util.EnumFacing").getEnumConstants();
        Object dispenser = call(call(Class.forName("net.minecraft.block.Block"), "func_149729_e", 23), "func_176223_P");
        Object buffer = Class.forName("ic2.core.block.machine.tileentity.TileEntityBetterItemBuffer").newInstance();
        call(world, "func_180501_a", center, call(buffer, "getBlockState"), 0);
        call(world, "func_175690_a", center, buffer);
        if (call(world, "func_175625_s", center) != buffer) throw new AssertionError("Buffer not in world");
        Class<?> ic2 = Class.forName("ic2.api.item.IC2Items");
        Object plate = call(ic2, "getItem", "plate", "tin");
        Method update = buffer.getClass().getDeclaredMethod("updateEntityServer");
        update.setAccessible(true);
        List<String> rows = new ArrayList<>();
        rows.add("module\tmodules\tneighbors\tdown\tup\tnorth\tsouth\twest\teast\tbuffer");
        for (String name : new String[]{"ejector", "pulling"}) {
            boolean pull = name.equals("pulling");
            Object upgrade = call(ic2, "getItem", "upgrade", name);
            for (int size : new int[]{1, 2, 3, 4, 5}) {
                int mask = 63;
                do {
                    call(buffer, "func_174888_l");
                    put(buffer, 9, upgrade, size);
                    if (!pull) put(buffer, 0, plate, size == 1 ? 1 : 17);
                    Object[] inventories = new Object[6];
                    for (int i = 0; i < 6; i++) {
                        Object pos = call(center, "func_177972_a", directions[i]);
                        if ((mask & (1 << i)) == 0) {
                            call(world, "func_175698_g", pos);
                            continue;
                        }
                        call(world, "func_180501_a", pos, dispenser, 2);
                        inventories[i] = call(world, "func_175625_s", pos);
                        call(inventories[i], "func_174888_l");
                        if (pull) put(inventories[i], 0, plate, size == 1 ? 1 : 17);
                    }
                    // Execute the installed upgrade once, before normal world ticking can drain stock.
                    update.invoke(buffer);
                    StringBuilder row = new StringBuilder(name).append('\t').append(size).append('\t').append(mask);
                    int nextMask = mask;
                    for (int i = 0; i < 6; i++) {
                        int n = inventories[i] == null ? -1 : count(inventories[i]);
                        row.append('\t').append(n);
                        if (size == 1 && !pull && n == 1) nextMask &= ~(1 << i);
                    }
                    int total = 0;
                    for (int slot = 0; slot < 9; slot++)
                        total += (Integer)call(call(buffer, "func_70301_a", slot), "func_190916_E");
                    rows.add(row.append('\t').append(total).toString());
                    if (size != 1 || pull) break;
                    if (nextMask == mask) throw new AssertionError("No recipient: " + row);
                    mask = nextMask;
                } while (mask != 0);
            }
        }
        Files.write(Paths.get("upgrades.tsv"), rows, StandardCharsets.UTF_8);
        Files.createFile(Paths.get("crafting.pass"));
    }
}
