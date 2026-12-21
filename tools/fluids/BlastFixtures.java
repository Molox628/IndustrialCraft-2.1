package ic2test.cells;

import ic2.port.explosion.Explosions;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class BlastFixtures {
    private static final int R=6;
    private static final BlockPos SITE=new BlockPos(8,192,8);
    private static Block block(String kind,int x,int y,int z) {
        if (x==0 && y==0 && z==0) return Blocks.AIR;
        if ("stone".equals(kind)) return Blocks.STONE;
        if ("soil".equals(kind)) return Blocks.DIRT;
        if ("wet".equals(kind) && x==1) return Blocks.WATER;
        if ("obsidian".equals(kind) && x==1) return Blocks.OBSIDIAN;
        if ("lava".equals(kind) && x==1) return Blocks.LAVA;
        if ("shield".equals(kind) && (x==1 || z==-1 && x<0)) return Blocks.BEDROCK;
        int distance=Math.max(Math.max(Math.abs(x),Math.abs(y)),Math.abs(z));
        if(distance<=1) return Blocks.AIR;
        if(distance==2) return (x+2*y+z)%3==0 ? Blocks.OAK_PLANKS : Blocks.AIR;
        if(distance==3) return (x+y+z)%2==0 ? Blocks.STONE : Blocks.DIRT;
        return distance==5 ? Blocks.DIRT : Blocks.AIR;
    }

    private static void run(ServerLevel level,String[] row) {
        var cells=new ArrayList<BlockPos>();
        var coords=new ArrayList<String>();
        for(int y=-R;y<=R;y++) for(int z=-R;z<=R;z++) for(int x=-R;x<=R;x++) {
            var pos=SITE.offset(x,y,z);
            var block=block(row[0],x,y,z);
            level.setBlock(pos,block.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
            if(block!=Blocks.AIR) {
                cells.add(pos);
                coords.add(x+","+y+","+z);
            }
        }
        float power=Float.parseFloat(row[2]);
        double offset=Double.parseDouble(row[3]);
        var center=Vec3.atLowerCornerOf(SITE).add(offset,offset,offset);
        switch(row[1]) {
            case "Electrical" -> Explosions.overload(level,SITE,power);
            case "Heat" -> Explosions.heat(level,SITE,power);
            case "Nuclear" -> Explosions.reactor(level,SITE,power);
            case "Normal" -> Explosions.explode(level,null,center,power,0,null);
            default -> throw new AssertionError(row[1]);
        }
        List<String> removed=new ArrayList<>();
        for(int i=0;i<cells.size();i++) if(level.isEmptyBlock(cells.get(i))) removed.add(coords.get(i));
        for(var drop:level.getEntitiesOfClass(ItemEntity.class,new AABB(SITE).inflate(10))) drop.discard();
        String fixture=row[0]+" "+row[1]+" "+power;
        if(!String.join("|",removed).equals(row[5]) || removed.size()!=Integer.parseInt(row[4])) {
            var original=List.of(row[5].split("[|]"));
            throw new AssertionError(fixture+" expected "+row[4]+" got "+removed.size()
                    +" missing "+original.stream().filter(s->!removed.contains(s)).limit(6).toList()
                    +" extra "+removed.stream().filter(s->!original.contains(s)).limit(6).toList());
        }
        System.out.println("IC2_BLAST_GRID "+fixture+" "+removed.size()+" / "+cells.size());
    }
    private static void strengths(ServerLevel level) {
        var registry=net.minecraft.core.registries.BuiltInRegistries.BLOCK;
        var bad=new ArrayList<String>();
        int count=0;
        try(var input=new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(BlastFixtures.class.getResourceAsStream("blasts-strengths.tsv")),StandardCharsets.UTF_8))) {
            input.readLine();
            String line;
            while((line=input.readLine())!=null) {
                String[] row=line.split("\t");
                String name=row[1];
                if(List.of("invalid","copper_ore","copper_block").contains(name)) continue;
                String key=switch(name) {
                    case "scanner" -> "scanner_machine";
                    case "crop" -> "crop_stick";
                    default -> name;
                };
                var matches=registry.keySet().stream().filter(id->id.getNamespace().equals("ic2"))
                        .filter(id->switch(key) {
                            case "cable" -> id.getPath().endsWith("_cable") && !id.getPath().equals("splitter_cable")
                                    && !id.getPath().equals("detector_cable");
                            case "fluid_pipe" -> id.getPath().contains("_pipe_");
                            default -> id.getPath().equals(key);
                        }).toList();
                if(matches.isEmpty()) bad.add("missing "+key);
                float hardness=Float.parseFloat(row[2]);
                float resistance=Float.parseFloat(row[3]);
                // Modern negative hardness represents an unbreakable block. A normal wall uses BlockWall,
                // while the old TileEntityWall entry was the special textured variant.
                if(key.equals("creative_generator")) { hardness=-1; resistance=3600000; }
                if(key.equals("wall")) resistance=18;
                for(var id:matches) {
                    var block=registry.getOptional(id).orElseThrow();
                    float actual=block.defaultBlockState().getDestroySpeed(level,SITE);
                    if(actual!=hardness || block.getExplosionResistance()!=resistance)
                        bad.add(id+" expected "+hardness+"/"+resistance+" got "+actual+"/"+block.getExplosionResistance());
                    count++;
                }
            }
        } catch(IOException e) { throw new AssertionError(e); }
        if(!bad.isEmpty() || count!=145) throw new AssertionError("IC2 block strengths "+count+" "+bad);
        System.out.println("IC2_STRENGTH_PASS "+count);
    }

    static void verify(ServerLevel level) {
        strengths(level);
        int n=0;
        try(var input=new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(BlastFixtures.class.getResourceAsStream("blasts.tsv")),StandardCharsets.UTF_8))) {
            input.readLine();
            String row;
            while((row=input.readLine())!=null) {
                run(level,row.split("\t",-1));
                n++;
            }
        } catch(IOException e) { throw new AssertionError(e); }
        finally {
            for (var pos:BlockPos.betweenClosed(SITE.offset(-R,-R,-R),SITE.offset(R,R,R)))
                level.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        }
        if(n!=16) throw new AssertionError("Incomplete blast fixture table");
    }
}
