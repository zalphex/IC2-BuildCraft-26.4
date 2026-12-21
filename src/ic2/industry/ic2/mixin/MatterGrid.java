package industry.ic2.mixin;

import java.util.List;
import industry.ic2.AdvancedRecipe;
import industry.ic2.IC2Profile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Vanilla discards blank edge rows and columns. A fixed IC2 recipe needs
 * the top-left offset, including in an automatic crafting machine. */
@Mixin(CraftingInput.class)
abstract class MatterGrid implements AdvancedRecipe.Origin {
    @Unique private int ic2$origin;
    @Override public int ic2$getOrigin(){return ic2$origin;}
    @Inject(method="ofPositioned",at=@At("RETURN"))
    private static void ic2$remember(int width,int height,List<ItemStack> grid,CallbackInfoReturnable<CraftingInput.Positioned> cir){
        if(width!=3||height!=3||!IC2Profile.classic())return;
        var result=cir.getReturnValue();
        if(result.input().isEmpty())return;
        ((MatterGrid)(Object)result.input()).ic2$origin=1+result.left()+3*result.top();
    }
}
