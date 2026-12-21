package industry.ic2;


import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;
import net.minecraft.core.registries.*;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.*;
import static industry.ic2.Stacks.*;

/** ConfigUtil-compatible lookups. Keep legacy metadata in the lookup table only. */
public final class IngredientNames {
    private static final Map<String,String> ALIASES=new LinkedHashMap<>();
    private record Selection(List<? extends String> terms,Set<String> identifiers){}
    private static final Map<ConfigValue<?>,Selection> selections=new ConcurrentHashMap<>();
    static volatile int epoch;
    static void invalidate(){epoch++;selections.clear();Mining.invalidate();}
    static boolean valid(String name){
        if(name.isEmpty()||name.length()>512)return false;
        String s=normalize(name);
        if(s.startsWith("#"))return Identifier.tryParse(s.substring(1))!=null;
        if(s.startsWith("OreDict:"))return s.matches("OreDict:[a-zA-Z0-9_]+(@[0-9*]+)?");
        return Identifier.tryParse(s)!=null||ALIASES.containsKey(s)||s.matches("[a-z0-9._/-]+:[a-z0-9._/-]+@(\\d+|\\*)");
    }
    static Set<String> ids(ConfigValue<List<? extends String>> option){
        var terms=option.get();
        if(terms.isEmpty())return Set.of();
        var old=selections.get(option);
        if(old!=null&&old.terms==terms)return old.identifiers;
        var mapped=new HashSet<String>();
        for(String term:terms){
            String key=normalize(term);
            var id=Identifier.tryParse(key);
            if(id!=null)mapped.add(id.toString());
            for(var stack:resolve(key))mapped.add(Stacks.id(stack));
        }
        var result=Set.copyOf(mapped);
        selections.put(option,new Selection(terms,result));
        return result;
    }
    private static String normalize(String query){
        String key=query.trim();
        if(key.startsWith("IC2:"))key="ic2:"+key.substring(4);
        if(key.endsWith("@*")&&!ALIASES.containsKey(key))key=key.substring(0,key.length()-2);
        return key;
    }
    private static final Map<String,String> NAMES=new HashMap<>();
    static {
        for(var row:Content.rows(IngredientNames.class,"ic2-ingredients.tsv")){
            ALIASES.put(row[0],row[1]);
            if(row[0].startsWith("ic2:")&&row[1].startsWith("ic2:")&&row[1].indexOf('|')<0)
                NAMES.putIfAbsent(row[1],row[0]);
        }
    }
    public static String legacy(ItemStack s){return NAMES.getOrDefault(id(s),id(s));}
    public static Set<String> names(){return Collections.unmodifiableSet(ALIASES.keySet());}
    public static List<ItemStack> resolve(String query){
        if(query==null||query.length()>512)return List.of();
        int n=1;
        var raw=normalize(query);int split=raw.lastIndexOf('*');
        if(split>0&&split+1<raw.length()){
            try{n=Integer.parseInt(raw.substring(split+1));}catch(NumberFormatException ex){return List.of();}
            if(n<1||n>99999)return List.of();
            raw=raw.substring(0,split);
        }
        var result=new LinkedHashMap<String,ItemStack>();
        var tokens=ALIASES.getOrDefault(raw,raw);
        if(raw.startsWith("OreDict:")&&raw.equals(tokens)){
            var params=Map.of("ingot","ingots","dust","dusts","gem","gems","ore","ores","nugget","nuggets","plate","plates","block","storage_blocks");
            var term=raw.substring(8);
            for(var e:params.entrySet())if(term.startsWith(e.getKey())){
                var material=term.substring(e.getKey().length()).replaceAll("([a-z])([A-Z])","$1_$2").toLowerCase(Locale.ROOT);
                tokens="#c:"+e.getValue()+"/"+material;break;
            }
        }
        for(String name:tokens.split("\\|")){
            if(name.isEmpty())continue;
            if(name.startsWith("#")){
                var key=Identifier.tryParse(name.substring(1));
                if(key!=null)BuiltInRegistries.ITEM.get(TagKey.create(Registries.ITEM,key)).ifPresent(values->{
                    for(var item:values)result.putIfAbsent(BuiltInRegistries.ITEM.getKey(item.value()).toString(),new ItemStack(item));
                });
            }else if(name.startsWith("^")||name.startsWith("Fluid:")||name.startsWith("ic2:fluid_cell!")){
                var f=name.startsWith("^")?name.substring(1):name.startsWith("Fluid:")?name.substring(6):name.substring(15);
                if(f.startsWith("ic2")&&!f.contains(":"))f="ic2:"+f.substring(3);
                var key=Identifier.tryParse(f);
                if(key!=null&&BuiltInRegistries.FLUID.containsKey(key))result.put(name,filled(key.toString(),1000));
            }else{
                var id=Identifier.tryParse(name.endsWith("@0")?name.substring(0,name.length()-2):name);
                if(id!=null)BuiltInRegistries.ITEM.getOptional(id).filter(i->i!=Items.AIR).ifPresent(i->result.put(id.toString(),new ItemStack(i)));
            }
        }
        for(var item:result.values())item.setCount(n);
        return List.copyOf(result.values());
    }
    public static String current(ItemStack s){
        if(s.isEmpty())return "∅";
        return id(s)+" × "+s.getCount()+" · "+legacy(s)+" @"+Upgrade.meta(s)+" · damage "+s.getDamageValue()+
            " · "+s.getComponentsPatch().toString();
    }
    public static int meta(ItemStack s){return Upgrade.meta(s);}
    private IngredientNames(){}
}
