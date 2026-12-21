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


import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.RecipeMap;
import net.neoforged.neoforge.common.crafting.SizedIngredient;

/** The supplied 8.0.0 registers the provider but has no built-in integration recipes. */
public final class IntegrationTable extends LaserTable {
    public record Recipe(Identifier key,SizedIngredient middle,List<SizedIngredient> rim,long cost,ItemStack result){
        public Recipe{
            rim=List.copyOf(rim);result=result.copy();
            if(rim.size()>8||cost<=0||result.isEmpty())throw new IllegalArgumentException("Invalid integration recipe");
        }
    }
    private static final Map<Identifier,Recipe> RECIPES=new LinkedHashMap<>();
    public static void register(Recipe recipe){
        if(RECIPES.putIfAbsent(recipe.key,recipe)!=null)throw new IllegalArgumentException("Duplicate integration recipe "+recipe.key);
    }
    private static final Map<RecipeMap,List<Recipe>> CACHE=new WeakHashMap<>();
    public static synchronized List<Recipe> recipes(RecipeMap map){
        return CACHE.computeIfAbsent(map,k->k.byType(LaserRecipe.INTEGRATION).stream()
            .map(h->new Recipe(h.id().identifier(),h.value().center().orElseThrow(),h.value().ingredients(),
                h.value().cost(),h.value().result().create())).sorted(Comparator.comparing(Recipe::key)).toList());
    }
    private final LaserRecipe.Cells slots=new LaserRecipe.Cells(this,9);
    private final int[] counts=new int[9];
    private Recipe task;
    public IntegrationTable(BlockPos p,BlockState s){super(p,s,10);}
    @Override public boolean canPlaceItem(int slot,ItemStack item){return slot>=0&&slot<9;}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack item,Direction side){return slot<9;}
    @Override public boolean canPlaceItemThroughFace(int slot,ItemStack item,Direction side){return slot>=0&&slot<10;}
    @Override protected void updatePlan(ServerLevel w){
        task=null;
        if(getItem(0).isEmpty())return;
        for(var recipe:recipes(w.recipeAccess().recipeMap())){
            if(LaserRecipe.integrate(slots,recipe.middle,recipe.rim,counts)){task=recipe;return;}
        }
        for(var recipe:RECIPES.values()){
            if(LaserRecipe.integrate(slots,recipe.middle,recipe.rim,counts)){task=recipe;return;}
        }
    }
    @Override public long target(){return task!=null&&output(9,1,List.of(task.result),false)?task.cost:0;}
    @Override public ItemStack panelItem(int i){return task==null?ItemStack.EMPTY:task.result;}
    @Override protected boolean complete(ServerLevel w){
        if(task==null||!output(9,1,List.of(task.result),true))return false;
        for(int i=0;i<counts.length;i++)if(counts[i]>0)removeItem(i,counts[i]);
        return true;
    }
}
