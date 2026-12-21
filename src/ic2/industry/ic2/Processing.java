package industry.ic2;

import java.util.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;

/** RecipeMap belongs to one datapack generation. A machine compares that identity on
 * each operation, so tags and recipes never straddle two different reloads. */
public final class Processing {
    public record Result(int cost,List<ItemStack> products,int duration,int fluid,int heat,int hardness,float xp,Identifier smeltingId) {
        public Result(int cost,List<ItemStack> products,int duration,int fluid,int heat,int hardness,float xp){
            this(cost,products,duration,fluid,heat,hardness,xp,null);
        }
        Result(int cost,List<ItemStack> products){this(cost,products,0,0,0,0,0);}
        public ItemStack product(){return products.isEmpty()?ItemStack.EMPTY:products.getFirst();}
    }
    private record Rule(ProcessRecipe recipe,Result result) {
        Rule(ProcessRecipe r){this(r,new Result(r.count(),r.results().stream().map(ItemStackTemplate::create).toList(),
            r.duration(),r.fluid(),r.heat(),r.hardness(),0));}
        Result match(ItemStack stack,boolean ignoreSize){
            if(!ignoreSize&&stack.getCount()<result.cost)return null;
            if(recipe.ingredient().getCustomIngredient() instanceof FluidPortion part){
                var move=Vessels.drain(stack,part.fluid()::equals,1000);
                if(move==null||move.amount()!=1000)return null;
                if(move.result().isEmpty())return result;
                var all=new ArrayList<>(result.products);all.add(move.result());
                return new Result(result.cost,List.copyOf(all));
            }
            return result;
        }
    }
    private static final Comparator<RecipeHolder<ProcessRecipe>> ORDER=Comparator
        .comparingInt((RecipeHolder<ProcessRecipe> r)->r.value().priority()).reversed()
        .thenComparing(r->r.id().identifier());

    private static final class Table {
        final Map<Item,List<Rule>> byItem=new IdentityHashMap<>();
        final List<Rule> general=new ArrayList<>();
        Table(List<RecipeHolder<ProcessRecipe>> recipes){
            for(var holder:recipes){
                var rule=new Rule(holder.value());
                var ingredient=rule.recipe.ingredient();
                if(ingredient.isSimple()){
                    ingredient.items().forEach(h->byItem.computeIfAbsent(h.value(),k->new ArrayList<>(general)).add(rule));
                }else{
                    // A non-simple predicate may accept items beyond its displayed examples.
                    general.add(rule);
                    for(var entries:byItem.values())entries.add(rule);
                }
            }
        }
        Rule select(ItemStack stack){
            for(var rule:byItem.getOrDefault(stack.getItem(),general))if(rule.recipe.accepts(stack))return rule;
            return null;
        }
    }
    private static final class Index {
        final Map<String,Table> machines=new HashMap<>();
        final List<RecipeHolder<ProcessRecipe>> all;
        Index(RecipeMap map){
            var rows=new ArrayList<RecipeHolder<ProcessRecipe>>();
            ProcessRecipe.TYPES.forEach((id,type)->{
                var sorted=map.byType(type).stream().sorted(ORDER).toList();
                rows.addAll(sorted);
                if(!sorted.isEmpty())machines.put(id,new Table(sorted));
            });
            all=List.copyOf(rows);
        }
    }
    private static final Map<RecipeMap,Index> TABLES=new WeakHashMap<>();
    private static synchronized Index index(RecipeMap map){return TABLES.computeIfAbsent(map,Index::new);}
    public static List<RecipeHolder<ProcessRecipe>> rows(RecipeMap map){return index(map).all;}
    private java.lang.ref.WeakReference<RecipeMap> source;
    private Index cached;
    private Table table(RecipeMap map,String id){
        if(source==null||!source.refersTo(map)){
            cached=index(map);
            source=new java.lang.ref.WeakReference<>(map);
        }
        return cached.machines.get(id);
    }
    public boolean applies(String id,ItemStack stack,ProcessRecipe recipe){
        var tab=table(ProductionRecipe.Client.current(),id);
        var selected=tab==null?null:tab.select(stack);
        return selected!=null&&selected.recipe==recipe&&stack.getCount()>=recipe.count();
    }
    private final RecipeManager.CachedCheck<SingleRecipeInput,SmeltingRecipe> furnace=RecipeManager.createCheck(RecipeType.SMELTING);
    public Result lookup(ServerLevel world,String id,ItemStack stack){return lookup(world,id,stack,false);}
    public Result lookup(ServerLevel world,String id,ItemStack stack,boolean ignoreSize) {
        if(stack.isEmpty())return null;
        switch(id) {
            case "recycler":
                return new Result(1,Balance.recyclable(Stacks.id(stack))?List.of(new ItemStack(Stacks.ic("scrap"))):List.of());
            case "iron_furnace":case "electric_furnace":case "induction_furnace":
                if(world==null)return null;
                var input=new SingleRecipeInput(stack);
                return furnace.getRecipeFor(input,world).map(r->new Result(1,List.of(r.value().assemble(input)),0,0,0,0,
                    r.value().experience(),r.id().identifier())).orElse(null);
            default:break;
        }
        var tab=table(world==null?ProductionRecipe.Client.current():world.recipeAccess().recipeMap(),id);
        if(tab==null)return null;
        var rule=tab.select(stack);
        return rule==null?null:rule.match(stack,ignoreSize);
    }
}
