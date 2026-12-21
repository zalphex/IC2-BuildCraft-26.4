package industry.ic2.mixin;

import industry.ic2.IC2Profile;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** IC2.load uses the 1.12 setResistance scale (3/5 in getExplosionResistance).
 * Alter the returned strength, leaving hardness and shared property objects intact. */
@Mixin(Block.class)
abstract class LegacyBlockResistance {
    @ModifyReturnValue(method="getExplosionResistance()F",at=@At("RETURN"))
    private float ic2$resistance(float original){
        if(!IC2Profile.legacyBlastResistance())return original;
        Block block=(Block)(Object)this;
        if(block==Blocks.OBSIDIAN||block==Blocks.ENCHANTING_TABLE||block==Blocks.ENDER_CHEST||
            block==Blocks.ANVIL||block==Blocks.CHIPPED_ANVIL||block==Blocks.DAMAGED_ANVIL)return 36F;
        if(block==Blocks.WATER||block==Blocks.LAVA)return 18F;
        return original;
    }
}
