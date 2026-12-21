package industry.ic2;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;

/** Translate a rectangular grid to vanilla's trimmed input and return remainders to their original slots. */
public final class Craft {
    /** Only machines that explicitly support a nine-slot crafting template opt in. */
    public interface TemplateGrid {default boolean acceptsTemplate(){return true;}}
    static boolean template(ServerLevel world,Machine target,RecipeHolder<?> choice){
        if(!(target instanceof TemplateGrid gridTarget)||!gridTarget.acceptsTemplate()||target.ghostCount()!=9||!(choice.value() instanceof CraftingRecipe recipe)
                ||recipe.placementInfo().isImpossibleToPlace())return false;
        var context=net.minecraft.world.item.crafting.display.SlotDisplayContext.fromLevel(world);
        for(var display:recipe.display()){
            int w,h;
            List<net.minecraft.world.item.crafting.display.SlotDisplay> ingredients;
            if(display instanceof net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay shaped){
                w=shaped.width();h=shaped.height();ingredients=shaped.ingredients();
            }else if(display instanceof net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay loose){
                w=h=3;ingredients=loose.ingredients();
            }else continue;
            if(w<1||w>3||h<1||h>3||ingredients.isEmpty()||ingredients.size()>w*h)continue;
            int x=w==1?1:0,y=h==1?1:0;
            var grid=new ArrayList<>(Collections.nCopies(9,ItemStack.EMPTY));
            for(int j=0;j<ingredients.size();j++){
                var stack=ingredients.get(j).resolveForFirstStack(context);
                if(!stack.isEmpty())grid.set(3*(y+j/w)+x+j%w,stack.copyWithCount(1));
            }
            if(craft(world,3,3,grid,recipe)==null)continue;
            for(int i=0;i<9;i++)target.template(i,grid.get(i));
            return true;
        }
        return false;
    }
    public record Batch(CraftingRecipe recipe,ItemStack result,List<ItemStack> remainder){}
    public static CraftingRecipe match(ServerLevel world,int width,int height,List<ItemStack> grid){
        var input=CraftingInput.of(width,height,grid);
        if(input.isEmpty())return null;
        return world.recipeAccess().getRecipeFor(RecipeType.CRAFTING,input,world).map(RecipeHolder::value).orElse(null);
    }
    public static Batch craft(ServerLevel world,int width,int height,List<ItemStack> grid,CraftingRecipe recipe){
        var positioned=CraftingInput.ofPositioned(width,height,grid);
        var input=positioned.input();
        if(input.isEmpty())return null;
        if(recipe==null)recipe=world.recipeAccess().getRecipeFor(RecipeType.CRAFTING,input,world).map(RecipeHolder::value).orElse(null);
        if(recipe==null||!recipe.matches(input,world))return null;
        var product=recipe.assemble(input);
        if(product.isEmpty())return null;
        var left=recipe.getRemainingItems(input);
        var rest=new ArrayList<>(Collections.nCopies(width*height,ItemStack.EMPTY));
        for(int i=0;i<left.size();i++){
            int n=(positioned.top()+i/input.width())*width+positioned.left()+i%input.width();
            if(n>=rest.size())return null;
            rest.set(n,left.get(i));
        }
        return new Batch(recipe,product,rest);
    }
    private Craft(){}
}
