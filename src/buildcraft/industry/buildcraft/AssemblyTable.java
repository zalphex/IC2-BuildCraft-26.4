package industry.buildcraft;

import industry.ic2.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import static industry.buildcraft.BuildCraft.*;


import net.minecraft.world.item.crafting.RecipeMap;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import com.mojang.serialization.Codec;

/** The recipe queue belongs to the table and remembers saved outputs while materials are missing. */
public final class AssemblyTable extends LaserTable {
    public enum State {POSSIBLE,SAVED,READY,ACTIVE}
    public record Recipe(String id,ItemStack result,long cost,List<SizedIngredient> ingredients){}
    private static final Map<RecipeMap,SortedMap<String,Recipe>> CACHE=new WeakHashMap<>();
    private static synchronized SortedMap<String,Recipe> table(RecipeMap map){
        return CACHE.computeIfAbsent(map,k->{
            var output=new TreeMap<String,Recipe>();
            for(var holder:k.byType(LaserRecipe.ASSEMBLY)){
                var recipe=holder.value();
                String key=holder.id().identifier().toString();
                output.put(key,new Recipe(key,recipe.result().create(),recipe.cost(),recipe.ingredients()));
            }
            return Collections.unmodifiableSortedMap(output);
        });
    }
    public static Collection<Recipe> recipes(RecipeMap map){return table(map).values();}
    public static Collection<Recipe> recipes(){return recipes(ProductionRecipe.Client.current());}
    private final LaserRecipe.Cells slots=new LaserRecipe.Cells(this,12);
    private final Set<String> selected=new TreeSet<>();
    private final List<ItemStack> legacy=new ArrayList<>();
    private SortedMap<String,Recipe> current;
    private final SortedMap<String,Recipe> saved=new TreeMap<>();
    private final List<Recipe> choices=new ArrayList<>();
    private final Set<String> ready=new HashSet<>();
    private final int[] spend=new int[12];
    private String selecting="";
    private Recipe task;
    private int page;
    AssemblyTable(BlockPos pos,BlockState s){super(pos,s,12);}
    private void updateCatalog(ServerLevel world){
        var catalog=table(world.recipeAccess().recipeMap());
        if(current==catalog)return;
        current=catalog;
        saved.clear();
        // Earlier files saved the displayed stack. Resolve these once against the
        // live recipes. Custom recipes with the same result keep independent keys.
        for(var stack:legacy){
            for(var r:catalog.values())if(ItemStack.isSameItemSameComponents(r.result,stack)){
                if(selecting.equals(Stacks.id(stack)))selecting=r.id;
                selected.add(r.id);break;
            }
        }
        legacy.clear();
        for(String id:selected){
            var recipe=catalog.get(id);
            if(recipe!=null)saved.put(id,recipe);
        }
    }
    private boolean prepare(Recipe recipe){return LaserRecipe.allocate(slots,recipe.ingredients,spend);}
    public void refresh(){if(level instanceof ServerLevel w)updatePlan(w);}
    @Override protected void updatePlan(ServerLevel w){
        updateCatalog(w);
        ready.clear();choices.clear();task=null;
        if(!isEmpty()){
            for(var r:current.values())if(prepare(r)){
                ready.add(r.id);choices.add(r);
            }
        }
        for(var r:saved.values())if(!ready.contains(r.id))choices.add(r);
        choices.sort(Comparator.comparing(Recipe::id));
        for(var r:choices)if(ready.contains(r.id)&&saved.containsKey(r.id)){
            if(task==null||r.id.equals(selecting))task=r;
            if(r.id.equals(selecting))break;
        }
        if(task!=null)Milestones.grant(this,"precision_crafting");
        selecting=task==null?"":task.id;
        page=Math.clamp(page,0,pages()-1);
    }
    public List<Recipe> choices(){return Collections.unmodifiableList(choices);}
    public int pages(){return Math.max(1,(choices.size()+11)/12);}
    public Recipe task(){return task;}
    public State state(int index){
        String key=choices.get(index).id;
        return key.equals(selecting)?State.ACTIVE:!saved.containsKey(key)?State.POSSIBLE:ready.contains(key)?State.READY:State.SAVED;
    }
    public boolean toggle(int index){
        if(index<0||index>=choices.size())return false;
        var recipe=choices.get(index);
        if(saved.remove(recipe.id)==null){
            saved.put(recipe.id,recipe);
            if(current.containsKey(recipe.id))selected.add(recipe.id);
        }else selected.remove(recipe.id);
        refresh();planChanged();return true;
    }
    @Override public long target(){return task==null?0:task.cost;}
    @Override protected boolean complete(ServerLevel w){
        if(task==null||!prepare(task))return false;
        for(int i=0;i<spend.length;i++)if(spend[i]>0)removeItem(i,spend[i]);
        Works.give(w,worldPosition,task.result.copy(),null);
        int start=choices.indexOf(task);
        for(int j=1;j<choices.size();j++){
            var r=choices.get((start+j)%choices.size());
            if(saved.containsKey(r.id)&&prepare(r)){selecting=r.id;break;}
        }
        return true;
    }
    @Override public void action(int event,Player p){
        if(event==12||event==13)page=Math.floorMod(page+(event==13?1:-1),pages());
        else if(event>=0&&event<12)toggle(event+page*12);
    }
    @Override public ItemStack panelItem(int i){
        int n=12*page+i;return n>=0&&n<choices.size()?choices.get(n).result:ItemStack.EMPTY;
    }
    @Override public void readings(Readings data){
        super.readings(data);data.put(Readings.A,page);data.put(Readings.B,pages());
        for(int i=0;i<12;i++){
            int n=page*12+i;
            data.put(Readings.DETAIL+i,n<choices.size()?state(n).ordinal():-1);
        }
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        out.putString("ActiveRecipe",selecting);
        if(!selected.isEmpty()){
            var ids=out.list("RecipeKeys",Codec.STRING);selected.forEach(ids::add);
        }
        var original=out.list("Saved",ItemStack.CODEC);
        legacy.forEach(original::add);
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        saved.clear();task=null;current=null;selected.clear();legacy.clear();
        selecting=in.getStringOr("ActiveRecipe","");
        for(String id:in.listOrEmpty("RecipeKeys",Codec.STRING))selected.add(id);
        for(var stack:in.listOrEmpty("Saved",ItemStack.CODEC))legacy.add(stack);
    }
}
