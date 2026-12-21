package industry.buildcraft;

import industry.ic2.ProductionRecipe;
import java.util.*;
import com.mojang.serialization.*;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import static industry.buildcraft.Station.MJ;

/** All liquid recipes come from the server. Oil's physical properties remain attached
 * to its fluid type, independently of whether a particular process has been disabled. */
public final class Refinery {
    public record Portion(String id,int amount) implements RecipeInput {
        @Override public ItemStack getItem(int i){return ItemStack.EMPTY;}
        @Override public int size(){return 0;}
        @Override public boolean isEmpty(){return amount<=0||id.isEmpty();}
    }
    public interface Liquid extends ProductionRecipe<Portion> {
        String input();
        default int needed(){return 1;}
        default int priority(){return 0;}
        @Override default boolean matches(Portion portion,Level level){
            return portion.amount()>=needed()&&portion.id().equals(input());
        }
        @Override default ItemStack assemble(Portion portion){return ItemStack.EMPTY;}
    }
    private static <R extends Liquid> RecipeType<R> type(String path){
        return RecipeType.simple(Identifier.fromNamespaceAndPath("buildcraft",path));
    }
    public static final RecipeType<Fuel> COMBUSTION=type("combustion");
    public static final RecipeType<Split> DISTILLING=type("distilling");
    public static final RecipeType<Exchange> HEATING=type("heating"),COOLING=type("cooling");
    private static final Codec<String> FLUID=Identifier.CODEC.validate(id->
        BuiltInRegistries.FLUID.containsKey(id)&&!id.toString().equals("minecraft:empty")?
        DataResult.success(id):DataResult.error(()->"Unknown fluid "+id)).xmap(Identifier::toString,Identifier::parse);
    private static final Codec<Long> POWER=Codec.DOUBLE.validate(v->
        Double.isFinite(v)&&v>=1.0/MJ&&v<=100000?DataResult.success(v):DataResult.error(()->"Invalid MJ amount"))
        .xmap(v->Math.round(v*MJ),v->v/(double)MJ);
    public record Fuel(String fluid,long power,int ticks,String waste,int residue,int priority) implements Liquid {
        @Override public RecipeSerializer<Fuel> getSerializer(){return FUEL_CODEC;}
        @Override public RecipeType<Fuel> getType(){return COMBUSTION;}
        @Override public String input(){return fluid;}
    }
    public record Split(String input,int amount,String gas,int upper,String liquid,int lower,long cost,int priority) implements Liquid {
        @Override public RecipeSerializer<Split> getSerializer(){return SPLIT_CODEC;}
        @Override public RecipeType<Split> getType(){return DISTILLING;}
        @Override public int needed(){return amount;}
    }
    public record Exchange(String in,String out,int amount,int before,int after,int priority) implements Liquid {
        @Override public RecipeSerializer<Exchange> getSerializer(){return after>before?HEAT_CODEC:COOL_CODEC;}
        @Override public RecipeType<Exchange> getType(){return after>before?HEATING:COOLING;}
        @Override public String input(){return in;}
    }
    private static final RecipeSerializer<Fuel> FUEL_CODEC=ProductionRecipe.serializer(
        RecordCodecBuilder.<Fuel>mapCodec(i->i.group(
            FLUID.fieldOf("input").forGetter(Fuel::fluid),
            POWER.fieldOf("mj_per_tick").forGetter(Fuel::power),
            Codec.intRange(1,Integer.MAX_VALUE).fieldOf("ticks_per_bucket").forGetter(Fuel::ticks),
            FLUID.optionalFieldOf("residue","").forGetter(Fuel::waste),
            Codec.intRange(0,10000).optionalFieldOf("residue_mb",0).forGetter(Fuel::residue),
            Codec.INT.optionalFieldOf("priority",0).forGetter(Fuel::priority)
        ).apply(i,Fuel::new)).validate(f->(f.residue==0)==f.waste.isEmpty()?DataResult.success(f):
            DataResult.error(()->"Provide both residue and residue_mb, or neither")));
    private static final RecipeSerializer<Split> SPLIT_CODEC=ProductionRecipe.serializer(
        RecordCodecBuilder.<Split>mapCodec(i->i.group(
            FLUID.fieldOf("input").forGetter(Split::input),
            Codec.intRange(1,4000).fieldOf("amount").forGetter(Split::amount),
            FLUID.fieldOf("gas").forGetter(Split::gas),
            Codec.intRange(1,4000).fieldOf("upper").forGetter(Split::upper),
            FLUID.fieldOf("liquid").forGetter(Split::liquid),
            Codec.intRange(1,4000).fieldOf("lower").forGetter(Split::lower),
            POWER.fieldOf("energy_mj").forGetter(Split::cost),
            Codec.INT.optionalFieldOf("priority",0).forGetter(Split::priority)
        ).apply(i,Split::new)));
    private static final MapCodec<Exchange> EXCHANGE=RecordCodecBuilder.mapCodec(i->i.group(
        FLUID.fieldOf("input").forGetter(Exchange::in),
        FLUID.optionalFieldOf("output","").forGetter(Exchange::out),
        Codec.intRange(1,2000).optionalFieldOf("amount",10).forGetter(Exchange::amount),
        Codec.intRange(-10,20).fieldOf("before").forGetter(Exchange::before),
        Codec.intRange(-10,20).fieldOf("after").forGetter(Exchange::after),
        Codec.INT.optionalFieldOf("priority",0).forGetter(Exchange::priority)
    ).apply(i,Exchange::new));
    private static final RecipeSerializer<Exchange> HEAT_CODEC=ProductionRecipe.serializer(EXCHANGE.validate(
        r->r.before<r.after?DataResult.success(r):DataResult.error(()->"Heating must raise temperature")));
    private static final RecipeSerializer<Exchange> COOL_CODEC=ProductionRecipe.serializer(EXCHANGE.validate(
        r->r.before>r.after?DataResult.success(r):DataResult.error(()->"Cooling must lower temperature")));
    static void register(IEventBus bus){
        ProductionRecipe.register(bus,"buildcraft",
            Map.of("combustion",COMBUSTION,"distilling",DISTILLING,"heating",HEATING,"cooling",COOLING),
            Map.of("combustion",FUEL_CODEC,"distilling",SPLIT_CODEC,"heating",HEAT_CODEC,"cooling",COOL_CODEC));
    }
    public final Map<String,Fuel> fuels;
    public final Map<String,Split> distilling;
    public final Map<String,Exchange> heating,cooling;
    private static <R extends Liquid> Map<String,R> index(RecipeMap map,RecipeType<R> type){
        var items=new TreeMap<String,R>();
        map.byType(type).stream().sorted(Comparator.comparingInt((RecipeHolder<R> h)->h.value().priority())
            .reversed().thenComparing(h->h.id().identifier())).forEach(h->items.putIfAbsent(h.value().input(),h.value()));
        return Collections.unmodifiableMap(items);
    }
    private Refinery(RecipeMap map){
        fuels=index(map,COMBUSTION);
        distilling=index(map,DISTILLING);
        heating=index(map,HEATING);
        cooling=index(map,COOLING);
    }
    private static final Map<RecipeMap,Refinery> CACHE=new WeakHashMap<>();
    public static synchronized Refinery of(RecipeMap map){return CACHE.computeIfAbsent(map,Refinery::new);}
    public static final class Access {
        private java.lang.ref.WeakReference<RecipeMap> source;
        private Refinery recipes;
        public Refinery get(Level level){
            var map=level instanceof ServerLevel w?w.recipeAccess().recipeMap():ProductionRecipe.Client.current();
            if(source==null||!source.refersTo(map)){
                recipes=of(map);source=new java.lang.ref.WeakReference<>(map);
            }
            return recipes;
        }
    }
}
