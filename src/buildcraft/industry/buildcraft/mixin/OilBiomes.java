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

@Mixin(BiomeSource.class)
abstract class OilBiomes implements OilClimate.Bound {
    @Unique private volatile OilClimate buildcraft$climate;
    @Override public OilClimate buildcraft$fields(){return buildcraft$climate;}
    @Override public void buildcraft$bind(OilClimate value){buildcraft$climate=value;}
    @Inject(method="possibleBiomes",at=@At("RETURN"),cancellable=true)
    private void buildcraft$includeOilFields(CallbackInfoReturnable<Set<Holder<Biome>>> callback){
        var climate=buildcraft$climate;
        if(climate!=null)callback.setReturnValue(climate.possible());
    }
}
