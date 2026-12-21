package industry.ic2.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Read the same temperature at the crop that vanilla uses for snow and freezing. */
@Mixin(Biome.class)
public interface BiomeClimate {
    @Invoker("getTemperature") float ic2$temperature(BlockPos pos,int seaLevel);
}
