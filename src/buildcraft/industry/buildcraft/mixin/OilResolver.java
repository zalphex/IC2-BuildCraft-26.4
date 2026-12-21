package industry.buildcraft.mixin;

import industry.buildcraft.OilClimate;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiNoiseBiomeSource.class)
abstract class OilResolver {
    /** Both the climate sampler used by /locate and the chunk-wide density sampler use quart coordinates. */
    @Inject(method={"createResolver","createResolverForChunk"},at=@At("RETURN"),cancellable=true)
    private void buildcraft$replaceBiomes(CallbackInfoReturnable<NoiseBiomeResolver> callback){
        var base=callback.getReturnValue();
        var binding=(OilClimate.Bound)this;
        callback.setReturnValue((x,y,z)->{
            var fields=binding.buildcraft$fields();var biome=base.getNoiseBiome(x,y,z);
            return fields==null?biome:fields.sample(biome,x,z);
        });
    }
}
