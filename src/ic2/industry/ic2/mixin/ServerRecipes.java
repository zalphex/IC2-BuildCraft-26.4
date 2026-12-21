package industry.ic2.mixin;

import java.util.Collection;
import industry.ic2.RecipeRules;
import net.minecraft.world.item.crafting.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RecipeManager.class)
abstract class ServerRecipes {
    @Shadow @Final @Mutable private RecipeMap recipes;
    @Shadow @Final @Mutable private Collection<RecipeHolder<?>> learnableRecipes;

    // Custom ingredients may query their tags when building a display. The initial recipe
    // registry has unbound tags, so filter once vanilla is ready to build its displays.
    @Inject(method="finalizeRecipeLoading",at=@At("HEAD"))
    private void ic2$outputFilters(CallbackInfo ci){
        RecipeMap value=RecipeRules.filter(recipes);
        if(value!=recipes){
            recipes=value;
            learnableRecipes=learnableRecipes.stream().map(r->value.byKey(r.id())).filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toList());
        }
    }
}