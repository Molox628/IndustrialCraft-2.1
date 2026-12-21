package ic2test.cells;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityFluidInteraction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.phys.Vec3;

/** A single scheduled step with the same starting levels as the reference Forge server. */
final class CurrentProbe {
    private static final BlockPos POS = new BlockPos(8, 300, 8);
    private static final int FLAGS = Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    private static List<String> data(String name) {
        try (var stream = CurrentProbe.class.getResourceAsStream(name)) {
            if (stream == null) throw new AssertionError("Missing " + name);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines().skip(1).toList();
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private static Block block(String id) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.parse(switch(id) {
            case "minecraft:web" -> "minecraft:cobweb";
            case "minecraft:portal" -> "minecraft:nether_portal";
            case "minecraft:reeds" -> "minecraft:sugar_cane";
            case "minecraft:snow_layer" -> "minecraft:snow";
            case "minecraft:carpet" -> "minecraft:white_carpet";
            default -> id;
        })).orElseThrow(() -> new AssertionError("No block " + id));
    }

    private static String value(ServerLevel level, BlockPos pos, Block base) {
        var state = level.getBlockState(pos);
        if (state.is(base)) return state.getValue(LiquidBlock.LEVEL).toString();
        return state.isAir() ? "." : "#";
    }

    private static void reset(ServerLevel level, int dir) {
        for (int y=-1; y<=1; y++) {
            var state = (y == dir ? Blocks.STONE : Blocks.AIR).defaultBlockState();
            for (int x=-5; x<=5; x++) for (int z=-5; z<=5; z++)
                level.setBlock(POS.offset(x,y,z), state, FLAGS);
        }
    }

    private static void lava(ServerLevel level) {
        var rows=data("currents.contacts.tsv");
        if (rows.size()!=1296) throw new AssertionError("Missing lava contacts");
        var empty=Blocks.AIR.defaultBlockState();
        reset(level, 2);
        for (String row : rows) {
            String[] r=row.split("\t");
            var adjacent=POS.offset(Integer.parseInt(r[1]),Integer.parseInt(r[2]),Integer.parseInt(r[3]));
            int depth=Integer.parseInt(r[4]);
            var lava=Blocks.LAVA.defaultBlockState().setValue(LiquidBlock.LEVEL,depth);
            var fluid=block("ic2:"+r[0]).defaultBlockState();
            boolean last=Boolean.parseBoolean(r[5]);
            level.setBlock(last ? adjacent : POS,last ? fluid : lava,FLAGS);
            level.setBlockAndUpdate(last ? POS : adjacent,last ? lava : fluid);
            var expected=r[6].equals("minecraft:flowing_lava") ? Blocks.LAVA : block(r[6]);
            var result=level.getBlockState(POS);
            if (!result.is(expected) || !level.getBlockState(adjacent).is(block(r[7])) ||
                    result.is(Blocks.LAVA) && result.getValue(LiquidBlock.LEVEL)!=depth)
                throw new AssertionError("Lava contact "+row+" got "+result+" and "+level.getBlockState(adjacent));
            level.setBlock(POS,empty,FLAGS);
            level.setBlock(adjacent,empty,FLAGS);
        }
    }

    private static void drops(ServerLevel level) {
        // Two pours can reach the same torch in the same tick. Only one receives its drops.
        var water=block("ic2:distilled_water").defaultBlockState();
        var box=new net.minecraft.world.phys.AABB(POS).inflate(1);
        reset(level,-1);
        // Enclose the two outlets. On an open platform either source could prefer
        // the nearer cliff on its own outside edge and never reach the torch.
        for (int dx=-2; dx<=2; dx++) for (int dz=-1; dz<=1; dz++)
            if (Math.abs(dx)==2 || dz!=0) level.setBlock(POS.offset(dx,0,dz),Blocks.GLASS.defaultBlockState(),FLAGS);
        level.setBlock(POS,Blocks.TORCH.defaultBlockState(),FLAGS);
        for (var side : List.of(POS.west(),POS.east())) level.setBlock(side,water,FLAGS);
        for (var side : List.of(POS.west(),POS.east(),POS.west(),POS.east()))
            level.getFluidState(side).tick(level,side,level.getBlockState(side));
        var drops=level.getEntitiesOfClass(ItemEntity.class,box,e -> e.getItem().is(Items.TORCH));
        if (drops.size()!=1 || drops.getFirst().getItem().getCount()!=1 ||
                !level.getBlockState(POS).is(water.getBlock()))
            throw new AssertionError("Simultaneous displacement "+drops+" at "+level.getBlockState(POS));
        drops.getFirst().discard();
        level.setBlock(POS,Blocks.BARREL.defaultBlockState(),FLAGS);
        var barrel=(net.minecraft.world.Container)level.getBlockEntity(POS);
        barrel.setItem(0,new ItemStack(Items.DIAMOND,5));
        level.setBlock(POS.west(),water,FLAGS);
        level.getFluidState(POS.west()).tick(level,POS.west(),water);
        if (level.getBlockEntity(POS)!=barrel || !barrel.getItem(0).is(Items.DIAMOND) ||
                barrel.getItem(0).getCount()!=5 || !level.getEntitiesOfClass(ItemEntity.class,box,
                        e -> e.getItem().is(Items.DIAMOND)).isEmpty())
            throw new AssertionError("Replaced storage or changed contents");
        barrel.clearContent();
    }

    private static void impulse(ServerLevel level) {
        for (var kind : ic2.port.fluids.FluidKind.values()) {
            var source=block(kind.id()).defaultBlockState();
            reset(level, 2);
            level.setBlock(POS,source,FLAGS);
            level.setBlock(POS.east(),source.setValue(LiquidBlock.LEVEL,1),FLAGS);
            var item=new ItemEntity(level,POS.getX()+.5,POS.getY()+.1,POS.getZ()+.5,
                    new ItemStack(Items.STONE),0,0,0);
            var physics=new EntityFluidInteraction();
            physics.update(item,!item.isPushedByFluid());
            physics.applyCurrentsTo(item);
            var expected=kind.rises() ? Vec3.ZERO : new Vec3(.014,0,0);
            if (item.getDeltaMovement().distanceToSqr(expected)>1e-10)
                throw new AssertionError("Current push "+kind+" expected "+expected+" got "+item.getDeltaMovement());
            item.discard();
        }
    }

    static void verify(ServerLevel level) {
        var inputs = data("currents-input.tsv");
        var expected = data("currents.tsv");
        if (inputs.size()!=376 || expected.size()!=inputs.size()) throw new AssertionError("Incomplete current dataset");
        List<String> errors = new ArrayList<>();
        try {
            drops(level);
            impulse(level);
            lava(level);
            for (int i=0; i<inputs.size(); i++) {
                String[] in=inputs.get(i).split("\t"), out=expected.get(i).split("\t");
                if (!in[0].equals(out[0]) || !in[1].equals(out[1])) throw new AssertionError("Order at " + i);
                var base=block("ic2:"+in[1]);
                int dir=Integer.parseInt(in[2]);
                reset(level, dir);
                for (String cell: in[3].split(" ")) {
                    var c=cell.split(",");
                    var p=POS.offset(Integer.parseInt(c[0]),dir*Integer.parseInt(c[1]),Integer.parseInt(c[2]));
                    var state=Character.isDigit(c[3].charAt(0)) ?
                            base.defaultBlockState().setValue(LiquidBlock.LEVEL,Integer.parseInt(c[3])) :
                            block(c[3]).defaultBlockState();
                    level.setBlock(p, state, FLAGS);
                }
                var fluid=level.getFluidState(POS);
                var vector=fluid.getFlow(level,POS);
                var ref=new Vec3(Double.parseDouble(out[2]),Double.parseDouble(out[3]),Double.parseDouble(out[4]));
                boolean current=vector.distanceToSqr(ref)<1e-12;
                fluid.tick(level,POS,level.getBlockState(POS));
                String result=value(level,POS,base)+value(level,POS.offset(0,dir,0),base)
                        +value(level,POS.east(),base)+value(level,POS.west(),base)
                        +value(level,POS.south(),base)+value(level,POS.north(),base);
                if (!current || !result.equals(out[6]+out[7]) || !level.getBlockState(POS.east()).is(block(out[8])))
                    errors.add("IC2_CURRENT_DIFF "+in[1]+" "+in[0]+" "+out[6]+out[7]+" vs "+result
                            +(current ? "" : " "+ref+" vs "+vector));
            }
        } finally { reset(level, 2); }
        if (!errors.isEmpty()) {
            errors.forEach(System.err::println);
            throw new AssertionError(errors.size()+" current differences, first "+errors.getFirst());
        }
    }
}
