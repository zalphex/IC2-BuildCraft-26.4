package industry.ic2.client.jei;

import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import mezz.jei.api.recipe.RecipeIngredientRole;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;
import industry.ic2.Stacks;

/** A single JEI page. The underlying machine table remains authoritative. */
public final class PlantPage {
    public record Port(RecipeIngredientRole role,List<ItemStack> alternatives,String fluid,int amount){}
    public final Identifier id;
    final List<Port> left=new ArrayList<>(),right=new ArrayList<>();
    Component top=Component.empty(),bottom=Component.empty();
    PlantPage(Identifier id){this.id=id;}
    public PlantPage title(Component label){top=label;return this;}
    public PlantPage note(Component label){bottom=label;return this;}
    public PlantPage note(String label){return note(Component.literal(label));}
    private PlantPage port(Port p){
        if(p.alternatives.isEmpty()&&p.fluid.isEmpty())throw new IllegalArgumentException("Empty ingredient in "+id);
        (p.role==OUTPUT?right:left).add(p);return this;
    }
    public PlantPage input(String id,int n){return input(Stacks.of(id,n));}
    public PlantPage input(ItemStack stack){return alternatives(List.of(stack));}
    public PlantPage alternatives(List<ItemStack> items){return port(new Port(INPUT,List.copyOf(items),"",0));}
    public PlantPage catalyst(List<ItemStack> items){return port(new Port(CRAFTING_STATION,List.copyOf(items),"",0));}
    public PlantPage output(String id,int n){return output(Stacks.of(id,n));}
    public PlantPage output(ItemStack stack){return port(new Port(OUTPUT,List.of(stack),"",0));}
    public PlantPage feed(String id,int amount){return port(new Port(INPUT,List.of(),id,amount));}
    public PlantPage drain(String id,int amount){return port(new Port(OUTPUT,List.of(),id,amount));}
    public static List<ItemStack> resolve(String options,int n){
        var items=new ArrayList<ItemStack>();
        for(var part:options.split("\\|")){
            if(part.startsWith("#")){
                for(var item:BuiltInRegistries.ITEM){
                    if(item==net.minecraft.world.item.Items.AIR)continue;
                    var stack=new ItemStack(item,n);
                    if(Stacks.matches(stack,part))items.add(stack);
                }
            }else if(part.startsWith("^")){
                items.add(Stacks.filled(part.substring(1),1000));
                if(part.equals("^minecraft:water"))items.add(new ItemStack(net.minecraft.world.item.Items.WATER_BUCKET));
            }else{
                var stack=Stacks.of(part,n);
                if(!stack.isEmpty())items.add(stack);
            }
        }
        return items;
    }
}
