package ic2.port.mining;

import ic2.port.equipment.LaserSetting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import static ic2.port.equipment.LaserSetting.*;

/** Firing geometry from ItemToolMiningLaser. Only an aimed shot may use the clicked block's centre. */
public final class LaserLauncher {
    public static boolean vertical(Vec3 look) { return Math.abs(look.y) >= 1 / Math.sqrt(2.0); }

    public static boolean launch(ServerPlayer player, ItemStack tool, LaserSetting mode, BlockPos aim) {
        var flight = LaserFlight.start(mode);
        Vec3 look = player.getLookAngle();
        Vec3 eye = player.getEyePosition();
        if (mode == SCATTER) {
            Vec3 right = look.cross(new Vec3(0, 1, 0));
            if (right.lengthSqr() < 1e-4) {
                double angle = Math.toRadians(player.getYRot()) - Math.PI / 2;
                right = new Vec3(Math.sin(angle), 0, -Math.cos(angle));
            } else right = right.normalize();
            Vec3 up = right.cross(look);
            boolean fired = false;
            for (int r = -2; r <= 2; r++) for (int u = -2; u <= 2; u++) {
                var direction = look.scale(8).add(right.scale(r)).add(up.scale(u)).normalize();
                fired |= LaserProjectile.launch(player, tool, flight, eye, direction);
            }
            return fired;
        }

        boolean vertical = mode.aimed() && vertical(look);
        if (mode.aimed()) {
            if (aim == null || vertical && mode == HORIZONTAL) return false;
            if (vertical) {
                look = new Vec3(0, Math.signum(look.y), 0);
                eye = new Vec3(aim.getX() + .5, eye.y, aim.getZ() + .5);
            } else {
                look = new Vec3(look.x, 0, look.z).normalize();
                eye = new Vec3(eye.x, aim.getY() + .5, eye.z);
            }
        }
        if (!LaserProjectile.launch(player, tool, flight, eye, look)) return false;
        if (mode != THREE_BY_THREE) return true;

        // Companion beams are parallel. In particular a diagonal look does not rotate the
        // horizontal grid away from the player's primary compass direction.
        boolean northSouth = player.getDirection().getAxis() == Direction.Axis.Z;
        for (int side = -1; side <= 1; side++) for (int height = -1; height <= 1; height++) {
            if (side == 0 && height == 0) continue;
            var origin = vertical ? eye.add(side, 0, height)
                    : northSouth ? eye.add(side, height, 0) : eye.add(0, height, side);
            LaserProjectile.launch(player, tool, flight, origin, look);
        }
        return true;
    }

    private LaserLauncher() {}
}
