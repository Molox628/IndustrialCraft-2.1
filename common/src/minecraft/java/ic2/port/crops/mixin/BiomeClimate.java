package ic2.port.crops.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** TileEntityCrop samples the biome at the crop's actual elevation. */
@Mixin(Biome.class)
public interface BiomeClimate {
    @Invoker("getTemperature")
    float ic2$temperature(BlockPos pos, int seaLevel);
}
