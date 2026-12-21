package industry.ic2.client;

import java.util.*;
import java.util.function.Consumer;
import industry.ic2.RecipeChoice;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** Short-lived completion callbacks for template-aware recipe viewers. */
public final class RecipeClient {
    private RecipeClient(){}
    private record Pending(int window,long expires,Consumer<Boolean> result){}
    private static int next;
    private static final Map<Integer,Pending> tasks=new HashMap<>();
    public static void choose(int window,Identifier id,Consumer<Boolean> consumer){
        expire(false);
        if(tasks.size()>=16){consumer.accept(false);return;}
        int token=++next;
        tasks.put(token,new Pending(window,System.nanoTime()+10_000_000_000L,consumer));
        ClientPacketDistributor.sendToServer(new RecipeChoice(window,token,id));
    }
    public static void complete(RecipeChoice.Result response){
        Pending waiting=tasks.remove(response.token());
        if(waiting!=null)waiting.result.accept(waiting.window==response.window()&&response.accepted());
    }
    static void expire(boolean all){
        if(tasks.isEmpty())return;
        long now=System.nanoTime();
        var failed=new ArrayList<Pending>();
        tasks.values().removeIf(t->(all||now>t.expires)&&failed.add(t));
        for(var t:failed)t.result.accept(false);
    }
}
