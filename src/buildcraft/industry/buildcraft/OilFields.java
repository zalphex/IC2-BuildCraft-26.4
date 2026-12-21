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


import com.mojang.serialization.MapCodec;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Each source chunk gets the old salted seed. A plan depends only on that seed, the climate and
 * the configured probabilities. A worldgen thread writes exclusively inside its own chunk, so
 * rivers of oil can cross a region boundary without touching a neighbouring protochunk.
 */
public final class OilFields implements Feature {
    private static final long SALT=-3438862373895731249L;
    private static final MapCodec<OilFields> CODEC=MapCodec.unit(new OilFields());
    @Override public MapCodec<OilFields> codec(){return CODEC;}
    static void register(IEventBus bus){
        var features=DeferredRegister.create(Registries.FEATURE_TYPE,MODID);
        features.register("oil_fields",()->CODEC);features.register(bus);
    }
    public enum Size { LAKE,MEDIUM,LARGE }
    public static final class Plan {
        public final Size size;
        public final int x,z,spread,depth,well,radius,spout;
        private final BitSet patch;
        private volatile int surface=Integer.MIN_VALUE;
        private int index(int a,int b){return (a+spread)*(2*spread+1)+b+spread;}
        public boolean lake(int a,int b){return Math.abs(a)<=spread&&Math.abs(b)<=spread&&patch.get(index(a,b));}
        public int area(){return patch.cardinality();}
        private void grow(Random r,float chance,int x,int z){
            if(r.nextFloat()>chance)return;
            patch.set(index(x,z),lake(x,z-1)||lake(x,z+1)||lake(x-1,z)||lake(x+1,z));
        }
        private void shoreline(Random r,int core){
            for(int i=-core;i<=core;i++)for(int j=-core;j<=core;j++)if(i*i+j*j<=core*core)patch.set(index(i,j));
            for(int d=1;d<spread;d++){
                float chance=(float)(spread+4-d)/(spread+4);
                grow(r,chance,0,d);grow(r,chance,0,-d);grow(r,chance,d,0);grow(r,chance,-d,0);
                for(int n=1;n<=d;n++){
                    grow(r,chance,n,d);grow(r,chance,n,-d);grow(r,chance,d,n);grow(r,chance,-d,n);
                    grow(r,chance,-n,d);grow(r,chance,-n,-d);grow(r,chance,d,-n);grow(r,chance,-d,-n);
                }
            }
        }
        private Plan(Random r,int x,int z,Size size){
            this.x=x;this.z=z;this.size=size;
            boolean big=size==Size.LARGE;
            spread=size==Size.MEDIUM?5+r.nextInt(10):25+r.nextInt(20);
            patch=new BitSet((spread*2+1)*(spread*2+1));shoreline(r,big?4:size==Size.LAKE?6:2);
            depth=r.nextDouble()<.5?1:2;
            if(size==Size.LAKE){well=radius=spout=0;return;}
            well=20+r.nextInt(10);
            radius=big?8+r.nextInt(9):4+r.nextInt(4);
            if(!Settings.spouts.get()){spout=0;return;}
            int a=(big?Settings.tallMin:Settings.shortMin).get(),b=(big?Settings.tallMax:Settings.shortMax).get();
            spout=a==b?a:Math.min(a,b)+r.nextInt(Math.abs(b-a));
        }
        private static int height(int dx,int dz,int r){
            int d=r*r-dx*dx-dz*dz;
            return d<0?-1:(int)Math.sqrt(d);
        }
        private int tube(){return size==Size.LARGE?(spout>0?1:radius):0;}
        private static int circle(int r){
            int sum=0;for(int a=-r;a<=r;a++)sum+=2*height(a,0,r)+1;
            return sum;
        }
        /** Original nominal source count, including overlapping members of the generated well. */
        public int sources(int bottom,int top){
            int n=area()*depth;if(size==Size.LAKE)return n;
            for(int i=-radius;i<=radius;i++)for(int j=-radius;j<=radius;j++){
                int length=height(i,j,radius);if(length>=0)n+=length*2+1;
            }
            if(spout>0){
                n+=circle(tube())*Math.max(1,top-well+1);
                for(int i=0;i<=tube();i++)n+=circle(i)*(spout+1);
            }
            if(size==Size.LARGE)n+=circle(tube())*(well-bottom+1);
            return n;
        }
        private int ground(WorldGenLevel level,ChunkGenerator generator){
            int value=surface;
            if(value==Integer.MIN_VALUE){
                value=generator.getFirstOccupiedHeight(x,z,Heightmap.Types.WORLD_SURFACE_WG,level,level.getLevel().getChunkSource().randomState());
                surface=value=Math.clamp(value,well,level.getMaxY()-1);
            }
            return value;
        }
    }
    public static final class Planner {
        private final ConcurrentHashMap<Long,Optional<Plan>> cache=new ConcurrentHashMap<>();
        private final ConcurrentLinkedQueue<Long> ages=new ConcurrentLinkedQueue<>();
        private final long xSeed,zSeed,salt;
        public Planner(long seed){
            var r=new Random(seed);xSeed=r.nextLong()>>3;zSeed=r.nextLong()>>3;salt=seed^SALT;
        }
        private Random random(int cx,int cz){return new Random((xSeed*cx+zSeed*cz)^salt);}
        public Plan evaluate(int cx,int cz,String biome){return sample(cx,cz,()->null,biome);}
        private Plan sample(int cx,int cz,Supplier<NoiseBiomeResolver> resolver,String id){
            double common=Settings.oilRate.get()/100;
            var r=random(cx,cz);int x=16*cx+8+r.nextInt(16),z=16*cz+8+r.nextInt(16);
            double large=r.nextDouble(),medium=r.nextDouble();
            if(id==null){
                // Even a boosted biome cannot pass the cut. Skip climate lookup in most cells.
                double max=common*(Settings.excessive.get().isEmpty()?1:30);
                if(Settings.surface.get().isEmpty()&&large>Settings.largeChance.get()*max&&medium>Settings.mediumChance.get()*max)return null;
                var b=resolver.get().getNoiseBiome(QuartPos.fromBlock(x),QuartPos.fromBlock(64),QuartPos.fromBlock(z));
                id=b.unwrapKey().map(k->k.identifier().toString()).orElse("");
            }
            if(!Settings.oilInBiome(id))return null;
            boolean surface=Settings.surface.get().contains(id);
            if(surface)common*=3;
            if(Settings.excessive.get().contains(id))common*=30;
            if(large<=Settings.largeChance.get()*common){
                // A large field wins before the second draw. Preserve the exact RNG stream for its shape.
                r=random(cx,cz);r.nextInt(16);r.nextInt(16);r.nextDouble();
                return new Plan(r,x,z,Size.LARGE);
            }
            if(medium<=Settings.mediumChance.get()*common)return new Plan(r,x,z,Size.MEDIUM);
            if(surface&&r.nextDouble()<=Settings.lakeChance.get()*common)return new Plan(r,x,z,Size.LAKE);
            return null;
        }
        private Plan lookup(int cx,int cz,Supplier<NoiseBiomeResolver> resolver){
            long k=ChunkPos.pack(cx,cz);
            var v=cache.get(k);
            if(v!=null)return v.orElse(null);
            var plan=Optional.ofNullable(sample(cx,cz,resolver,null));
            var previous=cache.putIfAbsent(k,plan);
            if(previous!=null)return previous.orElse(null);
            ages.add(k);
            while(cache.size()>8192){
                Long old=ages.poll();if(old==null)break;cache.remove(old);
            }
            return plan.orElse(null);
        }
    }
    private static final class Resolver implements Supplier<NoiseBiomeResolver> {
        final WorldGenLevel level;final ChunkGenerator generator;
        private NoiseBiomeResolver resolver;
        Resolver(WorldGenLevel level,ChunkGenerator generator){this.level=level;this.generator=generator;}
        public NoiseBiomeResolver get(){
            if(resolver==null)resolver=generator.getBiomeSource().createUncachedResolver(level.getLevel().getChunkSource().randomState());
            return resolver;
        }
    }
    // A non-overworld dimension can have its own terrain source and seed. Never
    // reuse the overworld climate or a cached field across two dimensions.
    private static final Map<ServerLevel,Planner> extra=new WeakHashMap<>();
    private static synchronized Planner forDimension(ServerLevel level){
        return extra.computeIfAbsent(level,w->new Planner(w.getSeed()));
    }
    @Override public boolean place(WorldGenLevel level,ChunkGenerator generator,RandomSource ignored,BlockPos origin){
        if(!Settings.oilInDimension(level.getLevel().dimension().identifier().toString())
            ||generator instanceof FlatLevelSource)return false;
        var source=generator.getBiomeSource();var climate=source instanceof OilClimate.Bound b?b.buildcraft$fields():null;
        var planner=climate==null||!level.getLevel().dimension().equals(Level.OVERWORLD)?forDimension(level.getLevel()):climate.planner;
        int cx=origin.getX()>>4,cz=origin.getZ()>>4;
        var lookup=new Resolver(level,generator);
        boolean made=false;
        for(int i=-5;i<=5;i++)for(int j=-5;j<=5;j++){
            var plan=planner.lookup(cx+i,cz+j,lookup);
            if(plan!=null)made|=apply(level,generator,cx<<4,cz<<4,plan);
        }
        return made;
    }

    private static boolean fill(WorldGenLevel level,BlockState oil,BlockPos.MutableBlockPos pos,int x,int z,int low,int high,boolean flowing){
        boolean changed=false;
        for(int y=Math.max(low,level.getMinY()+1),top=Math.min(high,level.getMaxY());y<=top;y++){
            pos.set(x,y,z);
            var old=level.getBlockState(pos);
            if(old==oil||old.hasBlockEntity()||old.is(Blocks.END_PORTAL_FRAME)||old.is(Blocks.BARRIER))continue;
            // Keep a ceiling of bedrock intact in dimensions explicitly opted in by a pack.
            if(old.is(Blocks.BEDROCK)&&y>=level.getMinY()+5)continue;
            if(level.setBlock(pos,oil,2)){
                changed=true;
                if(flowing)level.scheduleTick(pos.immutable(),oil.getFluidState().getType(),10);
            }
        }
        return changed;
    }
    public static boolean apply(WorldGenLevel level,ChunkGenerator generator,int minX,int minZ,Plan q){
        int r=Math.max(q.radius,q.spread);
        int x0=Math.max(minX,q.x-r),x1=Math.min(minX+15,q.x+r),z0=Math.max(minZ,q.z-r),z1=Math.min(minZ+15,q.z+r);
        if(x0>x1||z0>z1)return false;
        int bottom=level.getMinY();var oil=block("oil").defaultBlockState();
        var cursor=new BlockPos.MutableBlockPos();
        boolean placed=false;
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){
            int dx=x-q.x,dz=z-q.z;
            if(q.lake(dx,dz)){
                int top=level.getHeight(Heightmap.Types.WORLD_SURFACE_WG,x,z)-1;
                if(top>bottom+q.depth){
                    placed|=fill(level,oil,cursor,x,z,top+1-q.depth,top,true);
                }
            }
            if(q.size==Size.LAKE)continue;
            int h=Plan.height(dx,dz,q.radius);
            if(h>=0)placed|=fill(level,oil,cursor,x,z,q.well-h,q.well+h,false);
            if(dx*dx+dz*dz>q.tube()*q.tube())continue;
            int top=q.spout>0?q.ground(level,generator):q.well;
            if(q.size==Size.LARGE)placed|=fill(level,oil,cursor,x,z,bottom+1,q.well+1,false);
            if(q.spout>0){
                int end=top+q.spout*(1+(q.tube()==1&&dx==0&&dz==0?1:0));
                placed|=fill(level,oil,cursor,x,z,q.well,top,false);
                placed|=fill(level,oil,cursor,x,z,top,end,true);
            }
            if(dx==0&&dz==0&&q.size==Size.LARGE){
                var base=new BlockPos(x,bottom,z);
                if(level.setBlock(base,block("oil_spring").defaultBlockState(),2)){
                    if(level.getBlockEntity(base) instanceof OilSpring spring)spring.sources(q.sources(bottom,top));
                    level.scheduleTick(base,block("oil_spring"),6000);placed=true;
                }
            }
        }
        return placed;
    }
}