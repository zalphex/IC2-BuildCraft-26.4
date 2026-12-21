package industry.ic2;

import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.neoforged.neoforge.common.crafting.DataComponentIngredient;
import static industry.ic2.Stacks.*;

/** Viewer examples of the dynamic recipe. Each output must be produced by
 * the real special recipe. The examples never enter the recipe registry. */
public final class RecipeExamples {
    private RecipeExamples(){}
    private static final String PREFIX="example/";
    static final ResourceKey<Recipe<?>> SPECIAL=ResourceKey.create(Registries.RECIPE,Identifier.parse("ic2:craft/special"));
    public static boolean example(Identifier id){
        return id.getNamespace().equals("ic2")&&id.getPath().startsWith(PREFIX);
    }
    private static RecipeHolder<CraftingRecipe> sample(String key,List<ItemStack> grid){
        var input=CraftingInput.of(grid.size(),1,grid);
        var output=AdvancedRecipe.Dynamic.INSTANCE.assemble(input);
        if(output.isEmpty())return null;
        var ingredients=grid.stream().map(s->s.getComponentsPatch().isEmpty()?Ingredient.of(s.getItem()):
            DataComponentIngredient.of(false,s)).toList();
        var recipe=new ShapelessRecipe(new Recipe.CommonInfo(false),
            new CraftingRecipe.CraftingBookInfo(CraftingBookCategory.MISC,""),
            ItemStackTemplate.fromNonEmptyStack(output),ingredients);
        var id=Identifier.fromNamespaceAndPath("ic2",PREFIX+key);
        return new RecipeHolder<>(ResourceKey.create(Registries.RECIPE,id),recipe);
    }
    private static RecipeHolder<CraftingRecipe> refill(String key,Item ingredient,String name,int damage){
        var component=of("ic2:"+name);
        if(damage>0)ComponentItem.wear(component,damage);
        return sample(key,List.of(new ItemStack(ingredient),component));
    }
    private static RecipeHolder<CraftingRecipe> equipment(Item item){
        if(IC2Profile.classic()||item==Items.AIR)return null;
        var data=item.components().get(DataComponents.EQUIPPABLE);
        if(data==null||data.slot()!=EquipmentSlot.CHEST)return null;
        var id=BuiltInRegistries.ITEM.getKey(item);
        if(id.getNamespace().equals("ic2")&&!IC2Profile.visible(id.getPath()))return null;
        return sample("jetpack/"+id.getNamespace()+"/"+id.getPath(),
            List.of(of("ic2:jetpack_electric"),of("ic2:jetpack_attachment_plate"),new ItemStack(item)));
    }
    public static RecipeHolder<CraftingRecipe> find(Identifier id){
        if(!example(id))return null;
        var key=id.getPath().substring(PREFIX.length());
        return switch(key){
            case "redstone_rsh" -> refill(key,Items.REDSTONE,"rsh_condensator",10000);
            case "redstone_lzh" -> refill(key,Items.REDSTONE,"lzh_condensator",5000);
            case "lapis_lzh" -> refill(key,Items.LAPIS_LAZULI,"lzh_condensator",40000);
            case "sprayer" -> IC2Profile.classic()?refill(key,ic("pellet"),"foam_sprayer",0):null;
            default -> {
                if(!key.startsWith("jetpack/"))yield null;
                int slash=key.indexOf('/',8);
                if(slash<9||slash==key.length()-1)yield null;
                var item=Identifier.tryBuild(key.substring(8,slash),key.substring(slash+1));
                yield item==null?null:BuiltInRegistries.ITEM.getOptional(item).map(RecipeExamples::equipment).orElse(null);
            }
        };
    }
    public static List<RecipeHolder<CraftingRecipe>> all(){
        List<RecipeHolder<CraftingRecipe>> examples=new ArrayList<>();
        for(var key:List.of("redstone_rsh","redstone_lzh","lapis_lzh","sprayer")){
            var recipe=find(Identifier.parse("ic2:"+PREFIX+key));
            if(recipe!=null)examples.add(recipe);
        }
        if(!IC2Profile.classic())for(var item:BuiltInRegistries.ITEM){
            var recipe=equipment(item);
            if(recipe!=null)examples.add(recipe);
        }
        return List.copyOf(examples);
    }
}
