package ic2.port.devices;

import ic2.port.EnergyNetwork;
import ic2.port.config.ExperimentalConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

final class IndustrialCharge {
    static boolean accepts(int slot,String key) {
        return switch (slot) {
            case 0 -> key.equals("ic2:itnt");
            case 1 -> switch (key) {
                case "ic2:uranium_block","ic2:uranium_238","ic2:uranium_235","ic2:tiny_uranium_235",
                     "ic2:plutonium","ic2:tiny_plutonium" -> true;
                default -> false;
            };
            default -> false;
        };
    }
    static void tick(ServerLevel level, BlockPos pos, BlockState state, DeviceEntity tile) {
        // Migrate older saves that still store a countdown on the block.
        if (tile.progress <= 0 && !EnergyNetwork.signal(level,pos)) return;
        if (prime(level,pos,tile,null,false) || tile.progress <= 0 || tile.isRemoved()) return;
        // A disabled or no longer valid legacy countdown must not lock its inventory forever.
        if (level.getBlockEntity(pos) == tile) {
            tile.progress = 0;
            if (state.getValue(LIT)) level.setBlock(pos,state.setValue(LIT,false),Block.UPDATE_CLIENTS);
            tile.setChanged();
        }
    }

    static boolean prime(ServerLevel level,BlockPos pos,DeviceEntity tile,LivingEntity owner,boolean chain) {
        if(tile.priming || tile.isRemoved() || level.getBlockEntity(pos)!=tile) return false;
        boolean large=tile.name.equals("nuke");
        if(!large && !tile.name.equals("itnt")) return false;
        if(large && (!ExperimentalConfig.flag("protection/enableNuke",true) || tile.getItem(0).isEmpty()
                || !accepts(0,tile.itemId(0)) || !tile.getItem(1).isEmpty() && !accepts(1,tile.itemId(1)))) return false;
        int charges=tile.getItem(0).getCount(), material=tile.getItem(1).getCount();
        double power=large?5*Math.pow(charges,1d/3):5.5;
        int radius=0;
        if (large) {
            switch (tile.itemId(1)) {
                case "ic2:uranium_238" -> radius=charges;
                case "ic2:uranium_block" -> radius=6*charges;
                case "ic2:tiny_uranium_235" -> { radius=2*charges; if (charges>=64) power+=Math.pow(material,1.6)/18; }
                case "ic2:uranium_235" -> { radius=2*charges; if (charges>=32) power+=Math.pow(material,1.4)/2; }
                case "ic2:tiny_plutonium" -> { radius=3*charges; if (charges>=32) power+=Math.pow(material,2)/18; }
                case "ic2:plutonium" -> { radius=4*charges; if (charges>=16) power+=Math.pow(material,1.8)/2; }
            }
            power=Math.min(power,ExperimentalConfig.number("protection/nukeExplosionPowerLimit",60));
        }
        if (!(power > 0)) return false;
        var casing = tile.getItem(0).copy();
        var content = tile.getItem(1).copy();
        var entity=PrimedCharge.create(level,Vec3.atCenterOf(pos),large,(float)power,radius,owner,chain,tile.progress);
        tile.priming=true;
        try {
            if(!level.addFreshEntity(entity)) return false;
            if(!entity.isAlive() || tile.isRemoved() || level.getBlockEntity(pos)!=tile
                    || !ItemStack.matches(casing,tile.getItem(0)) || !ItemStack.matches(content,tile.getItem(1))) {
                entity.discard();
                return false;
            }
            var first=tile.removeItemNoUpdate(0);
            var second=tile.removeItemNoUpdate(1);
            if(!level.removeBlock(pos,false)) {
                entity.discard();
                if(!tile.isRemoved()) {
                    tile.setItem(0,first);
                    tile.setItem(1,second);
                    tile.setChanged();
                }
                return false;
            }
            sound(level,entity);
            return true;
        } finally {
            tile.priming=false;
        }
    }

    static void sound(ServerLevel level,PrimedCharge entity) {
        level.playSound(null,entity.getX(),entity.getY(),entity.getZ(),SoundEvents.TNT_PRIMED,SoundSource.BLOCKS,1,1);
    }
    private IndustrialCharge() {}
}
