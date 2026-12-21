package ic2.api.tile;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Extremely resistant blocks normally survive without stopping an IC2 explosion. Listed blocks shield it. */
public final class ExplosionWhitelist {
    private static final Set<Block> BLOCKS = Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    static { BLOCKS.add(Blocks.BEDROCK); }
    public static void addWhitelistedBlock(Block block) { BLOCKS.add(block); }
    public static void removeWhitelistedBlock(Block block) { BLOCKS.remove(block); }
    public static boolean isBlockWhitelisted(Block block) { return BLOCKS.contains(block); }
    private ExplosionWhitelist() {}
}
