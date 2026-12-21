package industry.buildcraft;

import industry.ic2.ProductionRecipe;
import java.util.*;
import com.mojang.serialization.*;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.crafting.SizedIngredient;

/** Server data packs use integer MJ, as in the original custom recipes. Tables work
 * in microjoules. An integration recipe has one mandatory centre and a shapeless rim. */
public record LaserRecipe(Optional<SizedIngredient> center,List<SizedIngredient> ingredients,
    int energy,ItemStackTemplate result) implements ProductionRecipe<LaserRecipe.Cells> {
    public record Cells(Container source,int size) implements RecipeInput {
        public Cells{if(size<1||size>12||size>source.getContainerSize())throw new IllegalArgumentException("Invalid grid");}
        @Override public ItemStack getItem(int i){return i>=0&&i<size?source.getItem(i):ItemStack.EMPTY;}
    }
    private static final Map<String,RecipeType<LaserRecipe>> TYPES=ProductionRecipe.types("buildcraft",List.of("assembly","integration"));
    public static final RecipeType<LaserRecipe> ASSEMBLY=TYPES.get("assembly"),INTEGRATION=TYPES.get("integration");
    private static final MapCodec<LaserRecipe> CODEC=RecordCodecBuilder.mapCodec(i->i.group(
        SizedIngredient.NESTED_CODEC.optionalFieldOf("center").forGetter(LaserRecipe::center),
        SizedIngredient.NESTED_CODEC.listOf(0,12).fieldOf("ingredients").forGetter(LaserRecipe::ingredients),
        Codec.intRange(1,Integer.MAX_VALUE).fieldOf("energy_mj").forGetter(LaserRecipe::energy),
        ItemStackTemplate.CODEC.fieldOf("result").forGetter(LaserRecipe::result)
    ).apply(i,LaserRecipe::new));
    private static final Map<String,RecipeSerializer<LaserRecipe>> SERIALIZERS=Map.of(
        "assembly",ProductionRecipe.serializer(CODEC.validate(r->r.center.isEmpty()&&!r.ingredients.isEmpty()&&
            r.ingredients.stream().allMatch(s->s.count()<=1188)?DataResult.success(r):
            DataResult.error(()->"Assembly needs 1-12 materials and no center"))),
        "integration",ProductionRecipe.serializer(CODEC.validate(r->r.center.isPresent()&&r.center.get().count()<=99&&
            r.ingredients.size()<=8&&r.ingredients.stream().allMatch(s->s.count()<=99)?DataResult.success(r):
            DataResult.error(()->"Integration needs a center and at most eight rim slots"))));
    static void register(IEventBus bus){ProductionRecipe.register(bus,"buildcraft",TYPES,SERIALIZERS);}
    public LaserRecipe{ingredients=List.copyOf(ingredients);}
    @Override public RecipeSerializer<LaserRecipe> getSerializer(){return SERIALIZERS.get(center.isPresent()?"integration":"assembly");}
    @Override public RecipeType<LaserRecipe> getType(){return center.isPresent()?INTEGRATION:ASSEMBLY;}
    @Override public ItemStack assemble(Cells input){return result.create();}
    public long cost(){return energy*Station.MJ;}
    @Override public boolean matches(Cells input,Level level){
        if(center.isPresent())return input.size()==9&&integrate(input,center.get(),ingredients,new int[9]);
        return allocate(input,ingredients,new int[input.size()]);
    }

    /** Fast path takes the first available stack. If two predicates intersect, an
     * augmenting path can move previous allocations, even partial stacks, without
     * consuming the same item twice. Construction is bounded by the table's 12 slots. */
    static boolean allocate(Cells input,List<SizedIngredient> needs,int[] spend){
        Arrays.fill(spend,0);
        for(int pos=0;pos<needs.size();pos++){
            var request=needs.get(pos);
            int left=request.count(),total=0;
            for(int i=0;i<input.size()&&left>0;i++){
                var stack=input.getItem(i);
                if(stack.isEmpty()||!request.ingredient().test(stack))continue;
                int available=stack.getCount();
                total+=available;
                int used=Math.min(left,available-spend[i]);
                left-=used;spend[i]+=used;
            }
            if(left>0)return total>=request.count()&&redistribute(input,needs,spend);
        }
        return true;
    }
    private static boolean redistribute(Cells input,List<SizedIngredient> needs,int[] spend){
        int n=needs.size(),sink=n+input.size(),root=sink+1,size=root+1;
        int[][] room=new int[size][size];
        int target=0;
        for(int slot=0;slot<input.size();slot++)room[n+slot][sink]=input.getItem(slot).getCount();
        for(int k=0;k<n;k++){
            var req=needs.get(k);
            target+=room[root][k]=req.count();
            for(int slot=0;slot<input.size();slot++){
                var stack=input.getItem(slot);
                if(!stack.isEmpty()&&req.ingredient().test(stack))room[k][n+slot]=stack.getCount();
            }
        }
        int[] previous=new int[size],queue=new int[size];
        while(target>0){
            Arrays.fill(previous,-1);
            previous[root]=root;queue[0]=root;
            int end=1;
            for(int head=0;head<end&&previous[sink]<0;head++){
                int from=queue[head];
                for(int to=0;to<=sink;to++)if(room[from][to]>0&&previous[to]<0){
                    previous[to]=from;queue[end++]=to;
                }
            }
            if(previous[sink]<0)return false;
            int count=target;
            for(int p=sink;p!=root;p=previous[p])count=Math.min(count,room[previous[p]][p]);
            for(int p=sink;p!=root;p=previous[p]){
                room[previous[p]][p]-=count;room[p][previous[p]]+=count;
            }
            target-=count;
        }
        for(int i=0;i<input.size();i++)spend[i]=room[sink][n+i];
        return true;
    }
    static boolean integrate(Cells input,SizedIngredient main,List<SizedIngredient> rim,int[] spend){
        if(!main.test(input.getItem(0)))return false;
        int occupied=0;
        for(int i=1;i<=8;i++)if(!input.getItem(i).isEmpty())occupied++;
        if(occupied!=rim.size())return false;
        Arrays.fill(spend,0);spend[0]=main.count();
        return arrange(input,rim,0,spend);
    }
    private static boolean arrange(Cells input,List<SizedIngredient> rim,int k,int[] spend){
        if(k==rim.size())return true;
        var need=rim.get(k);
        for(int i=1;i<=8;i++)if(spend[i]==0&&need.test(input.getItem(i))){
            spend[i]=need.count();
            if(arrange(input,rim,k+1,spend))return true;
            spend[i]=0;
        }
        return false;
    }
}
