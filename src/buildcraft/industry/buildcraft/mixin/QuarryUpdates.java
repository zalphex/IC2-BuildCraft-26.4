package industry.buildcraft.mixin;

import industry.buildcraft.Gantry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe real state changes including falling blocks, commands, pistons and world updates. */
@Mixin(ServerLevel.class)
abstract class QuarryUpdates {
    @Inject(method="sendBlockUpdated",at=@At("HEAD"))
    private void buildcraft$noticeChanges(BlockPos pos,BlockState oldState,BlockState newState,int flags,CallbackInfo info){
        if(oldState!=newState)Gantry.update((ServerLevel)(Object)this,pos);
    }
}
