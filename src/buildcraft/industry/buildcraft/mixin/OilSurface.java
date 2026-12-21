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

import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.condition.*;

@Mixin(BiomeCondition.class)
abstract class OilSurface {
    /** Desert surface rules in 26.4 check the exact biome id. Keep the oil field sandy. */
    @Inject(method="compile",at=@At("RETURN"),cancellable=true)
    private void buildcraft$includeDesert(MaterialRuleContext ctx,CallbackInfoReturnable<ConditionEvaluator> callback){
        if(ctx.possibleBiomes()!=null&&ctx.possibleBiomes().stream().noneMatch(b->b.is(OilClimate.DESERT)))return;
        var condition=(BiomeCondition)(Object)this;
        if(condition.biomes().stream().anyMatch(b->b.is(Biomes.DESERT))){
            var base=callback.getReturnValue();
            callback.setReturnValue(()->base.test()||ctx.getBiome().is(OilClimate.DESERT));
        }
    }
}
