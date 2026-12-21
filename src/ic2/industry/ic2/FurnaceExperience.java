package industry.ic2;

import java.util.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Counts completed smelts independently of the output slots, including automated extraction. */
final class FurnaceExperience {
    // Keep the rate earned at completion if a datapack later replaces the same recipe.
    private record Rate(Identifier recipe,float xp) {}
    private final Map<Rate,Integer> counts=new LinkedHashMap<>();
    private float legacy;

    void record(Processing.Result result){
        if(result.smeltingId()!=null&&result.xp()>0&&Float.isFinite(result.xp()))
            counts.merge(new Rate(result.smeltingId(),result.xp()),1,Math::addExact);
    }

    double expected(){
        double total=legacy;
        for(var e:counts.entrySet())total+=e.getKey().xp()*e.getValue();
        return total;
    }

    // AbstractFurnaceBlockEntity rounds count * rate as a float, once per recipe at payout.
    private static int points(ServerLevel world,float total){
        int whole=Mth.floor(total);
        float chance=Mth.frac(total);
        return chance>0&&world.getRandom().nextFloat()<chance?whole+1:whole;
    }

    int take(ServerLevel world){
        long amount=points(world,legacy);
        for(var e:counts.entrySet())amount+=points(world,e.getKey().xp()*e.getValue());
        legacy=0;
        counts.clear(); // A roll of zero also consumes that batch.
        return (int)Math.min(amount,Integer.MAX_VALUE);
    }

    void load(ValueInput in){
        counts.clear();
        legacy=(float)Math.max(0,in.getDoubleOr("Experience",0));
        if(!Float.isFinite(legacy))legacy=0;
        for(var entry:in.childrenListOrEmpty("SmeltedRecipes")){
            var id=Identifier.tryParse(entry.getStringOr("Recipe",""));
            int count=entry.getIntOr("Count",0);
            float xp=entry.getFloatOr("XP",0);
            if(id!=null&&count>0&&xp>0&&Float.isFinite(xp))counts.put(new Rate(id,xp),count);
        }
    }

    void save(ValueOutput out){
        if(legacy>0)out.putDouble("Experience",legacy);
        if(counts.isEmpty())return;
        var list=out.childrenList("SmeltedRecipes");
        counts.forEach((rate,count)->{
            var entry=list.addChild();
            entry.putString("Recipe",rate.recipe().toString());
            entry.putFloat("XP",rate.xp());
            entry.putInt("Count",count);
        });
    }
}
