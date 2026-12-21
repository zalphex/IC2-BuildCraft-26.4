package industry.ic2.mixin;

import industry.ic2.IndustrialBoat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.LavaFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 26.4 excludes a protected passenger from fluid height queries, yet dispatches
 * the block contact separately at their seated feet. The surface below the
 * electric hull cannot burn a rider. Lava falling on their head still can. */
@Mixin(LavaFluid.class)
abstract class ElectricHull {
    @Inject(method="entityInside",at=@At("HEAD"),cancellable=true)
    private void ic2$protectSeat(Level level,BlockPos pos,Entity rider,InsideBlockEffectApplier effects,CallbackInfo ci){
        if(rider.isPassenger()&&rider.getRootVehicle() instanceof IndustrialBoat boat&&
            boat.hull==IndustrialBoat.Hull.ELECTRIC&&pos.getY()<=boat.getY())ci.cancel();
    }
}
