package industry.buildcraft.client;


import industry.buildcraft.*;
import industry.ic2.Stacks;
import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.display.*;

/** Maps the original guide's page links to registry holders in this version. */
final class GuideIndex {
    static String label(String key){return Component.translatable("buildcraft.manual."+key).getString();}
    static String name(String id){return id.substring(id.lastIndexOf('/')+1);}
    record Article(String id,String category,String title,String source,ItemStack icon,String keywords){}
    record Grid(String kind,int width,List<List<ItemStack>> inputs,ItemStack result,long cost){}
    private final Map<String,List<Grid>> recipes=new HashMap<>(),usages=new HashMap<>();
    final Map<String,Article> articles=new LinkedHashMap<>();
    private final Map<String,String> legacy=new HashMap<>();
    private final Map<String,Article> target=new HashMap<>();
    static final List<String> categories=List.of("all","item","block","pipe","trigger","action","config","catalog");
    GuideIndex(List<RecipeDisplay> entries){
        var mc=Minecraft.getInstance();
        if(mc.level==null)throw new IllegalStateException("Guide opened outside of a level");
        for(var link:BuildCraft.rows("guide-links"))legacy.put(link[0],link[1]);
        var resources=mc.getResourceManager();
        var locale=mc.options.languageCode;
        var englishNames=new com.google.gson.JsonObject();
        try(var in=resources.openAsReader(BuildCraft.key("lang/en_us.json"))){
            englishNames=com.google.gson.JsonParser.parseReader(in).getAsJsonObject();
        }catch(IOException ignored){}
        for(var row:BuildCraft.rows("guide")){
            String id=row[2],kind=row[3],stem=name(id);
            var english=BuildCraft.key("guide/"+row[1]);
            var local=BuildCraft.key("guide/"+row[1].replace("/en_us/","/"+locale));
            String source;
            try(var in=resources.openAsReader(resources.getResource(local).isPresent()?local:english)){
                source=in.lines().collect(Collectors.joining("\n"));
            }catch(IOException ex){continue;}
            boolean generic=row[4].equals("-");
            if(!generic&&row[4].endsWith("_rf_pipe")&&!Settings.rfPipes())continue;
            var icon=BuildCraft.stack(!generic?row[4]:switch(kind){
                case "trigger","action"->"basic_gate";
                case "block"->"stirling_engine";
                default->"guide";
            });
            String title=generic?label(stem):icon.getHoverName().getString();
            if(title.startsWith("buildcraft.manual."))title=stem.replace('_',' ');
            if(source.contains("<note id=\"mark_info\">")){
                int start=source.indexOf("<note id=\"mark_info\">")+21,end=source.indexOf("</note>",start);
                if(end>start)articles.put("mark_info",new Article("mark_info","note",label("note"),source.substring(start,end),BuildCraft.stack("guide_note"),""));
            }
            var en=englishNames.get("block.buildcraft."+row[4]);
            if(en==null)en=englishNames.get("item.buildcraft."+row[4]);
            String searchable=en==null?title:en.getAsString();
            var value=new Article(id,kind,title,source,icon,(searchable+"\n"+title+" "+stem.replace('_',' ')+" "+source.replaceAll("<[^>]+>","")).toLowerCase(Locale.ROOT));
            articles.put(id,value);
            if(!generic)target.put(row[4],value);
        }
        var context=SlotDisplayContext.fromLevel(mc.level);
        for(var d:entries){
            List<SlotDisplay> slots;
            int width;
            String k="craft";
            if(d instanceof ShapedCraftingRecipeDisplay s){slots=s.ingredients();width=s.width();}
            else if(d instanceof ShapelessCraftingRecipeDisplay s){slots=s.ingredients();width=3;}
            else if(d instanceof FurnaceRecipeDisplay s){
                slots=List.of(s.ingredient());width=1;
                var station=s.craftingStation().resolveForFirstStack(context);
                k=station.is(Items.BLAST_FURNACE)?"blast":station.is(Items.SMOKER)?"smoker":station.is(Items.CAMPFIRE)?"campfire":"smelt";
            }
            else if(d instanceof StonecutterRecipeDisplay s){slots=List.of(s.input());width=1;k="cut";}
            else if(d instanceof SmithingRecipeDisplay s){slots=List.of(s.template(),s.base(),s.addition());width=3;k="smith";}
            else continue;
            var out=d.result().resolveForFirstStack(context);
            if(out.isEmpty()||width<1||width>3||slots.size()>3*width)continue;
            register(new Grid(k,width,slots.stream().map(s->s.resolveForStacks(context)).toList(),out,0));
        }
        for(var recipe:AssemblyTable.recipes()){
            var inputs=new ArrayList<List<ItemStack>>();
            for(var i:recipe.ingredients()){
                var list=i.ingredient().display().resolveForStacks(context);
                inputs.add(list.stream().map(s->s.copyWithCount(i.count())).toList());
            }
            if(inputs.stream().anyMatch(List::isEmpty))continue;
            register(new Grid("laser",3,inputs,recipe.result(),recipe.cost()/Station.MJ));
        }
        for(var grids:recipes.values())grids.sort(Comparator.<Grid>comparingInt(grid->-grid.result().getCount())
            .thenComparingInt(grid->Brush.color(grid.result()))
            .thenComparingInt(grid->grid.inputs().stream().flatMap(List::stream).anyMatch(s->s.is(grid.result().getItem()))?1:0));
        catalog=new ItemIndex(mc);
    }
    final ItemIndex catalog;
    private void register(Grid grid){
        recipes.computeIfAbsent(Stacks.id(grid.result()),k->new ArrayList<>()).add(grid);
        var used=new HashSet<String>();
        for(var group:grid.inputs)for(var s:group)if(!s.isEmpty()&&used.add(Stacks.id(s)))usages.computeIfAbsent(Stacks.id(s),k->new ArrayList<>()).add(grid);
    }
    String convert(String key,String data){
        String item=legacy.getOrDefault(key+"#"+data,legacy.get(key));
        return item==null?key:"buildcraft:"+item;
    }
    Article find(String id){
        var a=articles.get(id);
        if(a!=null)return a;
        var item=convert(id,"");
        var exact=catalog.get(item);
        if(exact!=null&&!item.startsWith("buildcraft:"))return exact;
        return item.startsWith("buildcraft:")?target.getOrDefault(item.substring(11),exact):exact;
    }
    Article find(ItemStack stack){
        var a=subject(stack);
        return a==null?catalog.get(stack):a;
    }
    Article subject(ItemStack stack){
        if(!BuildCraft.owns(stack))return null;
        String n=Stacks.path(stack);
        if(n.endsWith("_gate")&&!n.equals("flood_gate"))n="basic_gate";
        if(n.endsWith("_paintbrush"))n="paintbrush";
        if(n.endsWith("_wire"))n="white_wire";
        if(n.endsWith("_lens"))n="black_lens";
        if(n.endsWith("_filter"))n="black_filter";
        return target.get(n);
    }
    List<Grid> grids(ItemStack stack,boolean made){
        return grids(Stacks.id(stack),made);
    }
    List<Grid> grids(String id,boolean made){
        Map<String,List<Grid>> source=made?recipes:usages;
        String family=switch(id){
            case "buildcraft:white_wire"->"_wire";
            case "buildcraft:basic_gate"->"_gate";
            case "buildcraft:black_lens"->"_lens";
            case "buildcraft:black_filter"->"_filter";
            case "buildcraft:paintbrush"->"_paintbrush";
            default->"";
        };
        if(family.isEmpty())return source.getOrDefault(id,List.of());
        var combined=new LinkedHashSet<Grid>();
        for(var key:new TreeSet<>(source.keySet()))if(key.equals(id)||key.startsWith("buildcraft:")&&key.endsWith(family)&&!key.equals("buildcraft:flood_gate"))
            combined.addAll(source.get(key));
        return List.copyOf(combined);
    }
}
