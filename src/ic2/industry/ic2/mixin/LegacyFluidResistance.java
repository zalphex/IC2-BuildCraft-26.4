package industry.ic2.mixin;

import industry.ic2.IC2Profile;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Modern explosions also take the maximum with the liquid. The old override
 * covers both water blocks but only stationary lava. Keep waterlogging intact. */
@Mixin(ExplosionDamageCalculator.class)
abstract class LegacyFluidResistance {
    @ModifyExpressionValue(method="getBlockExplosionResistance",at=@At(value="INVOKE",
        target="Lnet/minecraft/world/level/material/FluidState;getExplosionResistance()F"))
    private float ic2$liquid(float original,Explosion explosion,BlockGetter level,BlockPos pos,BlockState state,FluidState fluid){
        if(IC2Profile.legacyBlastResistance()&&(state.is(Blocks.WATER)||state.is(Blocks.LAVA)&&fluid.isSource()))return 18F;
        return original;
    }
}
