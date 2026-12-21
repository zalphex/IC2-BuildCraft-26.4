package industry.ic2;


import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.ItemStackTemplate;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** Apply server output exclusions before recipe book indexing. The enabled-by-default path
 * keeps the original registry map, including the handles used by other mods. */
public final class RecipeRules {
    private RecipeRules(){}
    public static RecipeMap filter(RecipeMap all){
        if(!Balance.recipeReady())return all;
        IngredientNames.invalidate();
        var purge=new HashSet<String>(IngredientNames.ids(Balance.PURGED_OUTPUTS));
        boolean prefer=Balance.SMELT_IC2.get(),modified=false;
        if(Balance.NO_ENDER.get())purge.add("minecraft:ender_chest");
        boolean disable=!Balance.DISABLED_OUTPUTS.get().isEmpty()||!Balance.COINS.get();
        if(purge.isEmpty()&&!disable&&!prefer)return all;
        List<RecipeHolder<?>> kept=new ArrayList<>(all.values().size());
        for(var recipe:all.values()){
            boolean ours=recipe.id().identifier().getNamespace().equals("ic2");
            if((ours?disable:!purge.isEmpty())&&excluded(recipe,ours,purge))continue;
            var result=prefer?preferIndustrial(recipe):recipe;
            kept.add(result);
            modified|=result!=recipe;
        }
        if(!modified&&kept.size()==all.values().size())return all;
        return RecipeMap.createClient(kept);
    }
    // Avoid reinterpreting broad parent tags, compatibility-only tools, or an unknown
    // mod's custom cooking recipe. Keep the whole native book/XP/time/count definition.
    private static RecipeHolder<?> preferIndustrial(RecipeHolder<?> entry){
        if(!(entry.value() instanceof AbstractCookingRecipe recipe)||
            recipe.getClass()!=SmeltingRecipe.class&&recipe.getClass()!=BlastingRecipe.class)return entry;
        var shows=recipe.display();
        if(shows.size()!=1)return entry;
        var original=switch(shows.getFirst().result()){
            case SlotDisplay.ItemStackSlotDisplay d->d.stack();
            case SlotDisplay.ItemSlotDisplay d->new ItemStackTemplate(d.item());
            default->null;
        };
        if(original==null||!original.components().isEmpty())return entry;
        var id=BuiltInRegistries.ITEM.getKey(original.item().value());
        if(id.getNamespace().equals("ic2")||id.getPath().equals("copper_ingot")||id.getPath().equals("copper_block"))return entry;
        var replacement=original.item().tags()
            .filter(t->t.location().getNamespace().equals("c"))
            .filter(t->{
                String name=t.location().getPath();int part=name.indexOf('/');
                if(part<0)return name.equals("rubbers")||name.equals("resins")||name.equals("slags");
                return switch(name.substring(0,part)){
                    case "ingots","dusts","plates","tiny_dusts","dense_plates","crushed_ores","purified_ores","gems","storage_blocks","nuggets"->true;
                    default->false;
                };
            }).flatMap(tag->BuiltInRegistries.ITEM.get(tag).stream().flatMap(v->v.stream()))
            .map(h->h.value()).filter(i->BuiltInRegistries.ITEM.getKey(i).getNamespace().equals("ic2"))
            .min(Comparator.comparing(i->BuiltInRegistries.ITEM.getKey(i).getPath())).orElse(null);
        if(replacement==null)return entry;
        var common=new Recipe.CommonInfo(recipe.showNotification());
        var book=new AbstractCookingRecipe.CookingBookInfo(recipe.category(),recipe.group());
        var output=new ItemStackTemplate(replacement,original.count());
        AbstractCookingRecipe updated=recipe instanceof SmeltingRecipe?
            new SmeltingRecipe(common,book,recipe.input(),output,recipe.experience(),recipe.cookingTime()):
            new BlastingRecipe(common,book,recipe.input(),output,recipe.experience(),recipe.cookingTime());
        return new RecipeHolder<>(entry.id(),updated);
    }
    private static boolean excluded(RecipeHolder<?> entry,boolean ours,Set<String> purge){
        var recipe=entry.value();
        if(recipe instanceof ProcessRecipe process){
            var key=BuiltInRegistries.ITEM.getKey(process.results().getFirst().item().value()).toString();
            return ours?Balance.disabled(key):purge.contains(key);
        }
        var displays=recipe instanceof AdvancedRecipe adv?adv.originalDisplays():recipe.display();
        for(var display:displays){
            var output=switch(display.result()){
                case SlotDisplay.ItemStackSlotDisplay s->s.stack().item().value();
                case SlotDisplay.ItemSlotDisplay s->s.item().value();
                default->null;
            };
            if(output==null)continue;
            String name=BuiltInRegistries.ITEM.getKey(output).toString();
            if(ours?Balance.disabled(name):purge.contains(name))return true;
        }
        return false;
    }

    // Only the explicit legacy option queues ender chests. The personal inventory lives
    // on the player. Never touch it or mutate a chunk during block-entity registration.
    private static final Map<ServerLevel,Set<BlockPos>> removals=new WeakHashMap<>();
    public static void onLoad(EnderChestBlockEntity chest){
        if(chest.getLevel() instanceof ServerLevel server&&Balance.recipeReady()&&Balance.NO_ENDER.get()){
            var pos=chest.getBlockPos().immutable();
            server.getServer().execute(()->removals.computeIfAbsent(server,w->new HashSet<>()).add(pos));
        }
    }
    static void register(){
        NeoForge.EVENT_BUS.addListener(RecipeRules::finish);
        NeoForge.EVENT_BUS.addListener((TagsUpdatedEvent event)->IngredientNames.invalidate());
    }
    private static void finish(LevelTickEvent.Post event){
        if(!(event.getLevel() instanceof ServerLevel server))return;
        var queued=removals.remove(server);
        if(queued==null||!Balance.NO_ENDER.get())return;
        for(var pos:queued)if(server.isLoaded(pos)&&server.getBlockState(pos).is(Blocks.ENDER_CHEST)){
            if(server.removeBlock(pos,false))com.mojang.logging.LogUtils.getLogger().info(
                "IC2 disableEnderChest removed a chest at {} in {}",pos,server.dimension().identifier());
        }
    }
}
