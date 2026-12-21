package industry.ic2;

import net.minecraft.world.level.block.state.BlockState;

/** Constant for the lifetime of a state. Must rely only on its properties, not the level. */
public interface StateHardness {
    float hardness(BlockState state);
}
