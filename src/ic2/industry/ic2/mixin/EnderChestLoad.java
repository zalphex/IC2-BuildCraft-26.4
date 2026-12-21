package industry.ic2.mixin;

import industry.ic2.RecipeRules;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelChunk.class)
abstract class EnderChestLoad {
    @Inject(method="setBlockEntity",at=@At("RETURN"))
    private void ic2$observeChest(BlockEntity be,CallbackInfo ci){
        if(be instanceof EnderChestBlockEntity chest)RecipeRules.onLoad(chest);
    }
}
