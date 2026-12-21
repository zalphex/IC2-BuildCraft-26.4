package industry.buildcraft.mixin;

import java.util.List;
import industry.buildcraft.Gantry;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.EntityGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 1.12 GetCollisionBoxesEvent has no counterpart in 26.4 for moving, non-block gantries. */
@Mixin(EntityGetter.class)
public interface GantryCollisions {
    @Inject(method="getEntityCollisions",at=@At("RETURN"),cancellable=true)
    private void buildcraft$includeGantry(Entity entity,AABB box,CallbackInfoReturnable<List<VoxelShape>> result){
        if(this instanceof Level level){
            var original=result.getReturnValue();
            var updated=Gantry.collide(level,box,original);
            if(updated!=original)result.setReturnValue(updated);
        }
    }
}
