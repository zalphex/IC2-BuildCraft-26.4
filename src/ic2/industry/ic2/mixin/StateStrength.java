package industry.ic2.mixin;

import industry.ic2.StateHardness;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The state constructor has just read its map colour using these same state values.
 * Compute the stage-specific strength once, without an extra check on every dig or ray. */
@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class StateStrength {
    @ModifyExpressionValue(method="<init>",at=@At(value="FIELD",
        target="Lnet/minecraft/world/level/block/state/BlockBehaviour$Properties;destroyTime:F"))
    private float ic2$stateStrength(float original){
        BlockState state=(BlockState)(Object)this;
        return state.getBlock() instanceof StateHardness value?value.hardness(state):original;
    }
}
