package industry.ic2;

import java.util.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import static industry.ic2.Stacks.*;

/**
 * UU follows the minimum production cost over the current recipe graph.
 * Distinct alternatives for a single ingredient contribute their minimum, distinct slots add.
 * The key is the material, never a player's inventory, enchantments or stored energy.
 */
public final class MatterIndex {
    private static final Map<RecipeMap,MatterIndex> CACHE=new WeakHashMap<>();
    private static final double INF=Double.POSITIVE_INFINITY;
    private static final class Node {
        final String key;
        double value=INF;
        final List<RecipeEdge> uses=new ArrayList<>();
        boolean queued;
        Node(String key){this.key=key;}
    }
    private record Choice(List<Node> any,int n) {
        double value(){
            double best=INF;
            for(var node:any)best=Math.min(best,node.value);
            return best*n;
        }
    }
    private record RecipeEdge(double overhead,List<Choice> ingredients,Node output,int count){
        double cost(){
            double sum=overhead;
            for(var ingredient:ingredients){sum+=ingredient.value();if(!Double.isFinite(sum))return INF;}
            return sum/count;
        }
    }
    private final Map<String,Node> materials=new HashMap<>();
    private final ArrayDeque<Node> pending=new ArrayDeque<>();
    private Node node(String key){return materials.computeIfAbsent(key,Node::new);}
    static String key(ItemStack stack){
        return stack.is(ic("fluid_cell"))&&!fluid(stack).isEmpty()?id(stack)+"!"+fluid(stack):id(stack);
    }
    private Choice ingredient(Ingredient input){
        return new Choice(input.items().map(h->node(BuiltInRegistries.ITEM.getKey(h.value()).toString())).distinct().toList(),1);
    }
    private Choice input(String names,int count){
        ArrayList<Node> options=new ArrayList<>();
        for(var name:names.split("\\|")){
            if(name.startsWith("#")){
                var tag=TagKey.create(Registries.ITEM,Identifier.parse(name.substring(1)));
                BuiltInRegistries.ITEM.get(tag).ifPresent(items->items.forEach(h->options.add(node(BuiltInRegistries.ITEM.getKey(h.value()).toString()))));
            }else if(name.startsWith("^")){
                options.add(node("ic2:fluid_cell!"+name.substring(1)));
                if(name.equals("^minecraft:water"))options.add(node("minecraft:water_bucket"));
            }else options.add(node(name));
        }
        return new Choice(List.copyOf(options),count);
    }
    private void add(double cost,String output,int quantity,List<Choice> inputs){
        if(inputs.isEmpty()||quantity<1||output.isEmpty())return;
        var edge=new RecipeEdge(cost,inputs,node(output),quantity);
        var seen=new HashSet<Node>();
        for(var in:inputs)for(var n:in.any)if(seen.add(n))n.uses.add(edge);
    }
    private void lower(Node node,double amount){
        if(!(amount>=0&&node.value>amount+1E-9))return;
        node.value=amount;
        if(!node.queued){node.queued=true;pending.addLast(node);}
    }
    private void relax(){
        while(!pending.isEmpty()){
            Node n=pending.removeFirst();n.queued=false;
            for(var recipe:n.uses)lower(recipe.output,recipe.cost());
        }
    }
    private MatterIndex(ServerLevel level,RecipeMap map,Map<String,Double> scan){
        lower(node("ic2:iridium_ore"),Balance.IRIDIUM.get());
        lower(node("ic2:iridium_shard"),Balance.SHARD.get());
        if(!scan.isEmpty())scan.forEach((key,value)->lower(node(key),value));
        else for(var seed:Content.rows(MatterIndex.class,"ic2-uu-scan.tsv"))
            for(var key:seed[0].split("\\|"))lower(node(key),Double.parseDouble(seed[1]));
        for(var holder:map.byType(RecipeType.CRAFTING)){
            var r=holder.value();
            if(!(r.getClass()==ShapedRecipe.class||r.getClass()==ShapelessRecipe.class||r instanceof AdvancedRecipe))continue;
            var out=r.assemble(CraftingInput.EMPTY);
            if(!out.isEmpty())add(1,key(out),out.getCount(),r.placementInfo().ingredients().stream().map(this::ingredient).toList());
        }
        for(var holder:map.byType(RecipeType.SMELTING)){
            var r=holder.value();var out=r.assemble(new SingleRecipeInput(ItemStack.EMPTY));
            if(!out.isEmpty())add(14,key(out),out.getCount(),List.of(ingredient(r.input())));
        }
        for(var holder:Processing.rows(map)){
            var process=holder.value();
            var possible=process.samples(level).stream().filter(process::accepts).map(s->node(key(s))).distinct().toList();
            var inputs=List.of(new Choice(possible,process.count()));
            var amounts=new LinkedHashMap<String,Integer>();
            for(var product:process.results())amounts.merge(key(product.create()),product.count(),Integer::sum);
            amounts.forEach((id,count)->add(14,id,count,inputs));
        }
        for(var fuel:List.of("uranium","mox")){
            add(0,"ic2:"+fuel+"_fuel_rod",1,List.of(input("ic2:fuel_rod",1),input("ic2:"+fuel,1)));
            for(var count:List.of("","dual_","quad_")){
                String rod=count+fuel+"_fuel_rod";
                add(0,"ic2:depleted_"+rod,1,List.of(input("ic2:"+rod,1)));
            }
        }
        Canner.FOOD.forEach((food,n)->add(0,"ic2:filled_tin_can",Math.max(1,n),
            List.of(input(food,n<0?-n:1),input("ic2:tin_can",Math.max(1,n)))));
        var drops=Content.rows(MatterIndex.class,"ic2-scrap.tsv");
        double total=drops.stream().mapToDouble(r->Double.parseDouble(r[1])).sum();
        for(var row:drops)add(1,row[0],1,List.of(input("ic2:scrap_box",Math.max(1,(int)Math.round(total/Double.parseDouble(row[1]))))));
        // The recycler accepts almost every output. A single global minimum avoids N^2 comparisons.
        double cheapest=INF;
        while(true){
            relax();
            double min=INF;
            for(var n:materials.values())if(n.value<min&&Balance.recyclable(n.key))min=n.value;
            if(cheapest<=min+1E-9)break;
            cheapest=min;
            lower(node("ic2:scrap"),55.0*8/4000*107+8*min);
        }
        for(var n:materials.values())n.uses.clear();
    }
    public static MatterIndex get(ServerLevel level){
        return CACHE.computeIfAbsent(level.recipeAccess().recipeMap(),key->new MatterIndex(level,key,DropSurvey.values(level)));
    }
    static void refresh(ServerLevel level){CACHE.remove(level.recipeAccess().recipeMap());}
    public Map<String,Double> amounts(){
        var values=new TreeMap<String,Double>();
        for(var n:materials.values())if(Double.isFinite(n.value))values.put(n.key,n.value);
        return Collections.unmodifiableMap(values);
    }
    public double value(ItemStack stack){
        if(stack.isEmpty())return INF;
        var n=materials.get(key(stack));return n==null?INF:n.value;
    }
    public double buckets(ItemStack stack){return value(stack)*1E-5;}
    public int available(){return (int)materials.values().stream().filter(n->Double.isFinite(n.value)).count();}
    public ItemStack pattern(ItemStack original){
        if(original.isEmpty())return ItemStack.EMPTY;
        String id=key(original);var n=materials.get(id);
        if(n==null||!Double.isFinite(n.value)){
            id=Stacks.id(original);n=materials.get(id);
        }
        return n==null||!Double.isFinite(n.value)?ItemStack.EMPTY:of(id);
    }
}
