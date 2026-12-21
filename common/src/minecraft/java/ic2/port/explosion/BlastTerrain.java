package ic2.port.explosion;

import ic2.api.tile.ExplosionWhitelist;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** Lazy section snapshot. An explosion never forces a neighboring chunk to load. */
final class BlastTerrain implements Blast.Terrain {
    private static final double[] AIR={Blast.AIR}, UNLOADED={Blast.STOP};
    private final ServerLevel level;
    private final ServerExplosion event;
    private final Blast.Type type;
    private final ExplosionDamageCalculator calculator;
    private final int x0,y0,z0,cols,rows;
    private final double[][] cache;
    private final LevelChunkSection[] sections;
    private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();

    BlastTerrain(ServerExplosion event, Blast.Type type, ExplosionDamageCalculator calculator) {
        level=event.level();
        this.event=event;
        this.type=type;
        this.calculator=calculator;
        var center=BlockPos.containing(event.center());
        int radius=(int)Math.ceil(event.radius()/.4);
        x0=(center.getX()-radius)>>4;
        y0=(center.getY()-radius)>>4;
        z0=(center.getZ()-radius)>>4;
        cols=((center.getX()+radius)>>4)-x0+1;
        rows=((center.getZ()+radius)>>4)-z0+1;
        int count=cols*rows*(((center.getY()+radius)>>4)-y0+1);
        sections=new LevelChunkSection[count];
        cache=new double[count][];
    }

    @Override public double cost(int x,int y,int z) {
        int i=(((y>>4)-y0)*rows+(z>>4)-z0)*cols+(x>>4)-x0;
        double[] section=cache[i];
        if(section==null) {
            var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
            if (chunk==null) {
                cache[i]=UNLOADED;
                return Blast.STOP;
            }
            var content=chunk.getSection(level.getSectionIndex(y));
            if(content.hasOnlyAir()) {
                cache[i]=AIR;
                return Blast.AIR;
            }
            sections[i]=content;
            cache[i]=section=new double[4096];
        }
        if(section.length==1) return section[0];
        int k=(y&15)*256+(z&15)*16+(x&15);
        if(section[k]!=0) return section[k];
        var state=sections[i].getBlockState(x&15,y&15,z&15);
        if(state.isAir()) return section[k]=Blast.AIR;
        pos.set(x,y,z);
        float resistance=calculator.getBlockExplosionResistance(event,level,pos,state,state.getFluidState())
                .orElse(state.getBlock().getExplosionResistance());
        // IC2.init rewrote vanilla resistances in 1.12.2. The legacy setter stored 3/5
        // of its argument as the effective value. Limit this adjustment to IC2 blasts.
        if (state.is(Blocks.WATER) || state.is(Blocks.LAVA)) resistance=18;
        else if (state.is(Blocks.OBSIDIAN) || state.is(Blocks.ENCHANTING_TABLE) || state.is(Blocks.ENDER_CHEST)
                || state.is(Blocks.ANVIL) || state.is(Blocks.CHIPPED_ANVIL) || state.is(Blocks.DAMAGED_ANVIL))
            resistance=36;
        else if (state.hasBlockEntity()
                && level.getBlockEntity(pos) instanceof ic2.port.energy.WireEntity wire)
            resistance=wire.hardened() ? 18 : .5f;
        return section[k]=Blast.absorption(type,state.is(Blocks.WATER),resistance,
                resistance>500 && ExplosionWhitelist.isBlockWhitelisted(state.getBlock()));
    }
}
