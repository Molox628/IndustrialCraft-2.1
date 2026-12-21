package ic2.port.audio;

import ic2.port.reactor.ReactorEntity;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** Particle rates and offsets from the 2.8.222 client tile ticks. */
final class MachineParticles {
    private static final DustParticleOptions BLUE = new DustParticleOptions(0x0000ff, 1);

    private static final DustParticleOptions GREEN = new DustParticleOptions(0x00ff00, 1);

    static void tick(ClientLevel level, BlockPos pos, BlockState state, String name, int signal) {
        var random = level.getRandom();
        switch (name) {
            case "macerator" -> {
                if (random.nextInt(8) != 0) return;
                for (int i = 0; i < 4; i++) {
                    double x = pos.getX() + .2 + random.nextFloat() * .6;
                    double y = pos.getY() + .9 + random.nextFloat() * .2;
                    double z = pos.getZ() + .2 + random.nextFloat() * .6;
                    level.addParticle(ParticleTypes.SMOKE, x, y, z, 0, 0, 0);
                }
            }
            case "generator", "iron_furnace", "coke_kiln" -> {
                if (!state.hasProperty(HORIZONTAL_FACING)) return;
                boolean kiln = name.equals("coke_kiln");
                if (random.nextInt(8) == 0) {
                    var side = state.getValue(HORIZONTAL_FACING);
                    double x = pos.getX() + .5 + side.getStepX() * .52;
                    double y = pos.getY() + random.nextFloat() * (kiln ? .625 : .375);
                    double z = pos.getZ() + .5 + side.getStepZ() * .52;
                    double offset = random.nextFloat() * .625 - .3125;
                    if (side.getAxis() == Direction.Axis.X) z += offset;
                    else x += offset;
                    level.addParticle(ParticleTypes.SMOKE, x, y, z, 0, 0, 0);
                    level.addParticle(ParticleTypes.FLAME, x, y, z, 0, 0, 0);
                }
                if (!name.equals("generator") && random.nextDouble() < .1)
                    level.playLocalSound(pos.getX() + .5, pos.getY() + (kiln ? .5 : 0), pos.getZ() + .5,
                            SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 1, 1, false);
            }
            case "nuclear_reactor" -> {
                int heatThousands = signal >> 2;
                if (heatThousands < 2) return;
                if (random.nextInt(8) == 0) heat(level, pos, heatThousands);
                // Each attached chamber has its own 1 in 8 chance. Never fetch an
                // unloaded neighbour or count a disconnected chamber twice.
                if (!(level.getBlockEntity(pos) instanceof ReactorEntity reactor)) return;
                for (var side : Direction.values()) {
                    if (random.nextInt(8) != 0) continue;
                    var chamber = pos.relative(side);
                    if (reactor.ownsChamber(chamber)) heat(level, chamber, heatThousands);
                }
            }
            case "teleporter" -> teleport(level, pos, signal > 0, 2);
        }
    }

    private static void heat(ClientLevel level, BlockPos pos, int heatThousands) {
        // The flame threshold draw follows all smoke positions, even for an empty burst.
        int density = level.getRandom().nextInt(heatThousands);
        scatter(level, pos, ParticleTypes.SMOKE, pos.getY() + .95, density);
        int threshold = 3 + level.getRandom().nextInt(4);
        if (density > threshold) {
            scatter(level, pos, ParticleTypes.FLAME, pos.getY() + 1, density - threshold);
        }
    }

    private static void scatter(ClientLevel world, BlockPos origin, ParticleOptions kind, double height, int count) {
        var rng = world.getRandom();
        while (count-- > 0) {
            float x = origin.getX() + rng.nextFloat();
            float z = origin.getZ() + rng.nextFloat();
            world.addParticle(kind, x, height, z, 0, 0, 0);
        }
    }

    static void teleport(ClientLevel level, BlockPos pos, boolean green, int pairs) {
        var random = level.getRandom();
        for (int i = 0; i < pairs * 2; i++)
            level.addParticle(green ? GREEN : BLUE, pos.getX() + random.nextFloat(),
                    pos.getY() + 1 + i % 2 + random.nextFloat(), pos.getZ() + random.nextFloat(), 0, 0, 0);
    }

    private MachineParticles() {}
}
