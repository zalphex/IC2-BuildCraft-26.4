package industry.ic2;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.InclusiveRange;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import static net.neoforged.neoforge.common.ModConfigSpec.*;

/** Settings which must be resolved before the server creates its worldgen registries. */
public final class OreSettings {
    private OreSettings(){}
    static BooleanValue trees,normalize,iridium;
    static IntValue checks,updates;
    static DoubleValue density,treeDensity;
    private static ConfigValue<List<? extends String>> banned;
    public enum Distribution {
        UNIFORM,TRIANGLE,RAMP,REVRAMP,SMOOTH;
        /** Number of distinct height values is the inclusive span, not the top coordinate. */
        public int offset(RandomSource random,int span){
            if(span<=1)return 0;
            return switch(this){
                case UNIFORM->random.nextInt(span);
                case TRIANGLE->random.nextInt((span>>>1)+1)+random.nextInt(span-(span>>>1));
                case RAMP->span-1-(int)Math.sqrt(random.nextInt(span*span));
                case REVRAMP->(int)Math.sqrt(random.nextInt(span*span));
                case SMOOTH->{
                    int a=(span*4+6)/7,b=((span-a+1)*2+2)/3,c=span-a-b+2;
                    yield random.nextInt(a)+random.nextInt(b)+random.nextInt(c);
                }
            };
        }
    }
    public enum Ore {
        LEAD(8,4,-56,24),TIN(25,6,-48,40),URANIUM(20,3,-60,12);
        final int count,size,low,high;
        public final String name;
        BooleanValue enabled;
        IntValue attempts,vein,from,to;
        EnumValue<Distribution> distribution;
        Ore(int count,int size,int low,int high){
            this.count=count;this.size=size;this.low=low;this.high=high;name=name().toLowerCase(Locale.ROOT);
        }
        void define(ModConfigSpec.Builder b){
            b.push(name);
            enabled=b.define("enabled",true);
            attempts=b.comment("Mean count of attempts per chunk at density 1.").defineInRange("count",count,0,256);
            vein=b.defineInRange("size",size,1,64);
            from=b.comment("Lower endpoint at a standard Overworld floor of Y -64.").defineInRange("minHeight",low,-2032,2031);
            to=b.comment("Inclusive upper endpoint.").defineInRange("maxHeight",high,-2032,2031);
            distribution=b.defineEnum("distribution",Distribution.TRIANGLE);
            b.pop();
        }
        boolean custom(){
            return !enabled.get()||density.get()!=1d||!normalize.get()||attempts.get()!=count||vein.get()!=size||
                from.get()!=low||to.get()!=high||distribution.get()!=Distribution.TRIANGLE;
        }
        double scale(WorldGenLevel level){
            return enabled.get()&&attempts.get()>0?density.get()*heightFactor(level):0;
        }
        private int y(WorldGenLevel level,int coordinate){
            long height=normalize.get()?(long)level.getMinY()+(long)((coordinate+64)*heightFactor(level)):coordinate;
            return Math.clamp(height,level.getMinY(),level.getMaxY());
        }
        void sample(WorldGenLevel level,RandomSource random,BlockPos origin,double factor,Consumer<BlockPos> output){
            if(factor<=0)return;
            double n=attempts.get()*factor;
            int amount=Math.clamp(Math.round(random.nextGaussian()*Math.sqrt(n)+n),0,4096);
            int min=y(level,from.get()),max=y(level,to.get());
            int span=Math.max(1,max-min+1);
            var shape=distribution.get();
            for(int i=0;i<amount;i++){
                int x=origin.getX()+random.nextInt(16),z=origin.getZ()+random.nextInt(16);
                output.accept(new BlockPos(x,min+shape.offset(random,span),z));
            }
        }
    }
    private static double heightFactor(WorldGenLevel level){
        return normalize.get()?Math.max(1,level.getSeaLevel()+1)/64d:1d;
    }
    static double trees(WorldGenLevel level){
        return trees.get()&&!banned.get().contains(level.getLevel().dimension().identifier().toString())?treeDensity.get():0d;
    }
    static void register(IEventBus bus,ModContainer container){
        var b=new ModConfigSpec.Builder();
        b.push("worldgen");
        trees=b.define("rubberTree",true);
        banned=b.comment("Dimension identifiers where wild rubber trees are disabled. Planted saplings still grow.")
            .defineListAllowEmpty("rubberTreeBlacklist",List.<String>of(),()->"minecraft:overworld",
                s->s instanceof String id&&net.minecraft.resources.Identifier.tryParse(id)!=null);
        treeDensity=b.defineInRange("treeDensityFactor",1.0,0.0,64.0);
        density=b.comment("Applies to lead, tin and uranium. Iridium retains both ancient debris passes.")
            .defineInRange("oreDensityFactor",1.0,0.0,64.0);
        normalize=b.comment("Scale configured heights and density with sea level, preserving Y -64 as the normal floor.")
            .define("normalizeHeight",true);
        checks=b.comment("Checks per tick for adding missing deposits to existing terrain. Zero disables it. Back up your world before enabling.")
            .defineInRange("retrogenCheckLimit",0,0,4096);
        updates=b.comment("Maximum fully surrounded chunks decorated per tick if checks are enabled.")
            .defineInRange("retrogenUpdateLimit",2,0,128);
        for(var ore:Ore.values())ore.define(b);
        iridium=b.define("iridium.enabled",true);
        b.pop();
        container.registerConfig(ModConfig.Type.STARTUP,b.build(),"ic2-worldgen.toml");
        bus.addListener(DepositPack::packs);
        RetroGeneration.register(bus);
    }
    /** Used only by the optional override pack. Stock worlds retain the normal vanilla placement chain. */
    public record Scatter(Ore ore) implements PlacementModifier {
        static final MapCodec<Scatter> CODEC=Codec.STRING.xmap(s->Ore.valueOf(s.toUpperCase(Locale.ROOT)),v->v.name)
            .fieldOf("metal").xmap(Scatter::new,Scatter::ore);
        @Override public MapCodec<Scatter> codec(){return CODEC;}
        @Override public void modify(PlacementContext c,RandomSource random,BlockPos pos,Consumer<BlockPos> emit){
            ore.sample(c.level(),random,pos,ore.scale(c.level()),emit);
        }
        @Override public InclusiveRange<Integer> modifyXzDomain(InclusiveRange<Integer> input){
            return new InclusiveRange<>(input.minInclusive(),input.maxInclusive()+15);
        }
    }
}
