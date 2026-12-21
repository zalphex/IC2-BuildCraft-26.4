package industry.ic2;

import java.io.*;
import java.util.*;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.nio.charset.StandardCharsets;

public record Layout(int w,int h,String bg,int px,int py,int delta,boolean title,List<Cell> slots,List<Element> draw) {
    public record Cell(String kind,int i,int x,int y,String label,int style) {
        public boolean display(){return switch(kind){
            case "ghost","craft","pattern","offer","locked","display","mirror"->true;
            default->false;
        };}
    }
    public record Element(String kind,int x,int y,int w,int h,String key,int n,int u,int v,int sw,int sh){}
    public Layout {slots=List.copyOf(slots);draw=List.copyOf(draw);}
    private static final Map<String,Layout> LAYOUTS=new java.util.concurrent.ConcurrentHashMap<>();
    public static void register(String namespace,Class<?> source) {
        try(var raw=Objects.requireNonNull(source.getResourceAsStream("/"+namespace+"-gui.json"));
            var data=new InputStreamReader(raw,StandardCharsets.UTF_8)){
            Map<String,Layout> table=new Gson().fromJson(data,new TypeToken<Map<String,Layout>>(){}.getType());
            table.forEach((n,layout)->{
                if(LAYOUTS.putIfAbsent(namespace+":"+n,layout)!=null)throw new IllegalArgumentException(n);
            });
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    public static Layout get(String key){return LAYOUTS.get(key);}
    public static Set<String> names(){return Set.copyOf(LAYOUTS.keySet());}
    public List<Element> buttons(){return draw.stream().filter(x->x.kind().equals("button")).toList();}
}
