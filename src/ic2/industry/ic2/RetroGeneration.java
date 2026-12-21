package industry.ic2;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.RuleTest;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.*;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.*;
import static industry.ic2.OreSettings.Ore;

/** One monotonically increasing density record per decorated chunk. Retrogen is opt-in.
 * Checking a neighbour never requests a new chunk or a loading ticket. */
public final class RetroGeneration {
    private RetroGeneration(){}
    public record Scale(float trees,float lead,float tin,float uranium,boolean iridium){
        static final Scale EMPTY=new Scale(0,0,0,0,false);
        static final MapCodec<Scale> CODEC=RecordCodecBuilder.mapCodec(i->i.group(
            Codec.FLOAT.fieldOf("trees").forGetter(Scale::trees),Codec.FLOAT.fieldOf("lead").forGetter(Scale::lead),
            Codec.FLOAT.fieldOf("tin").forGetter(Scale::tin),Codec.FLOAT.fieldOf("uranium").forGetter(Scale::uranium),
            Codec.BOOL.fieldOf("iridium").forGetter(Scale::iridium)).apply(i,Scale::new));
        public boolean below(Scale target){
            return trees+1e-5<target.trees||lead+1e-5<target.lead||tin+1e-5<target.tin||uranium+1e-5<target.uranium||
                !iridium&&target.iridium;
        }
        public Scale merge(Scale value){
            return new Scale(Math.max(trees,value.trees),Math.max(lead,value.lead),Math.max(tin,value.tin),
                Math.max(uranium,value.uranium),iridium||value.iridium);
        }
    }
    private static final DeferredRegister<AttachmentType<?>> TYPES=DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES,"ic2");
    private static final Supplier<AttachmentType<Scale>> APPLIED=TYPES.register("deposits",()->AttachmentType.builder(()->Scale.EMPTY).serialize(Scale.CODEC).build());
    private static final Map<ServerLevel,Work> queues=new WeakHashMap<>();
    private static final class Work {
        final LongLinkedOpenHashSet pending=new LongLinkedOpenHashSet();
        final Scale aim;
        final long a,b,seed;
        long checked,updated;
        Work(ServerLevel w){
            aim=target(w);seed=w.getSeed();
            var random=new Random(seed);a=random.nextLong()>>3;b=random.nextLong()>>3;
        }
        void tick(ServerLevel w){
            int inspect=Math.min(OreSettings.checks.get(),pending.size()),budget=OreSettings.updates.get();
            if(inspect==0||budget==0)return;
            var cache=w.getChunkSource();
            while(inspect-->0&&budget>0&&!pending.isEmpty()){
                long key=pending.removeFirstLong();int x=ChunkPos.getX(key),z=ChunkPos.getZ(key);
                var chunk=cache.getChunkNow(x,z);checked++;
                if(chunk==null||!applied(chunk).below(aim))continue;
                // Modern feature geometry can also reach the neighbouring chunk to the north or west.
                if(!ready(w,x,z)){pending.add(key);continue;}
                var middle=chunk.getPos().getMiddleBlockPosition(w.getSeaLevel());
                if(!w.getBiome(middle).is(BiomeTags.IS_OVERWORLD))continue;
                decorate(w,chunk,aim,(a*x+b*z)^seed);updated++;budget--;
            }
        }
        boolean ready(ServerLevel w,int x,int z){
            for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)if(w.getChunkSource().getChunkNow(x+i,z+j)==null)return false;
            return true;
        }
    }
    public static Scale target(ServerLevel level){
        return new Scale((float)OreSettings.trees(level),(float)Ore.LEAD.scale(level),(float)Ore.TIN.scale(level),
            (float)Ore.URANIUM.scale(level),OreSettings.iridium.get());
    }
    public static Scale applied(LevelChunk chunk){return chunk.getExistingData(APPLIED).orElse(Scale.EMPTY);}
    public static long updated(ServerLevel w){var work=queues.get(w);return work==null?0:work.updated;}
    public static int pending(ServerLevel w){var work=queues.get(w);return work==null?0:work.pending.size();}
    private static void loaded(ChunkEvent.Load event){
        if(!(event.getLevel() instanceof ServerLevel w)||!w.dimension().equals(Level.OVERWORLD))return;
        var chunk=event.getChunk();
        var work=queues.computeIfAbsent(w,Work::new);
        if(event.isNewChunk()){
            if(!work.aim.equals(Scale.EMPTY)){
                chunk.setData(APPLIED,work.aim);chunk.markUnsaved();
            }
        }else if(OreSettings.checks.get()>0&&OreSettings.updates.get()>0&&applied(chunk).below(work.aim)){
            work.pending.add(chunk.getPos().pack());
        }
    }
    static void register(IEventBus bus){
        TYPES.register(bus);
        var events=NeoForge.EVENT_BUS;
        events.addListener(RetroGeneration::loaded);
        events.addListener((ChunkEvent.Unload e)->{
            if(e.getLevel() instanceof ServerLevel w){
                var work=queues.get(w);if(work!=null)work.pending.remove(e.getChunk().getPos().pack());
            }
        });
        events.addListener((LevelEvent.Unload e)->{if(e.getLevel() instanceof ServerLevel w)queues.remove(w);});
        events.addListener((LevelTickEvent.Post e)->{
            if(e.getLevel() instanceof ServerLevel w){
                var work=queues.get(w);if(work!=null&&!work.pending.isEmpty())work.tick(w);
            }
        });
    }
    private static void decorate(ServerLevel level,LevelChunk chunk,Scale aim,long seed){
        var old=applied(chunk);var random=new Random(seed);long rubber=random.nextLong();
        random.nextLong(); // The original copper seed is reserved, but only Minecraft generates copper.
        long tin=random.nextLong(),uranium=random.nextLong(),lead=random.nextLong();
        var pos=chunk.getPos();var origin=new BlockPos(pos.getMinBlockX(),0,pos.getMinBlockZ());
        if(aim.trees>old.trees)Terrain.Grove.grow(level,level.getChunkSource().getGenerator(),RandomSource.create(rubber),
            origin,aim.trees-old.trees,Heightmap.Types.WORLD_SURFACE);
        ore(level,origin,lead,Ore.LEAD,aim.lead-old.lead);
        ore(level,origin,tin,Ore.TIN,aim.tin-old.tin);
        ore(level,origin,uranium,Ore.URANIUM,aim.uranium-old.uranium);
        if(aim.iridium&&!old.iridium){
            iridium(level,origin,random.nextLong(),true);
            iridium(level,origin,random.nextLong(),false);
        }
        chunk.setData(APPLIED,old.merge(aim));chunk.markUnsaved();
    }
    // OreFeature writes directly to locked LevelChunkSections. On a live world a vein can touch
    // chunks already saved before their neighbour was processed. Record the candidates during
    // the native test, then notify the owning chunks after BulkSectionAccess releases its locks.
    private record Watch(RuleTest target,LongArrayList touched) implements RuleTest {
        public boolean test(BlockState state,BlockPos pos,RandomSource rng){
            if(!target.test(state,pos,rng))return false;
            touched.add(pos.asLong());
            return true;
        }
        public MapCodec<? extends RuleTest> codec(){return MapCodec.unit(this);}
    }
    private static void ore(ServerLevel w,BlockPos start,long seed,Ore ore,double extra){
        if(extra<=1e-5)return;
        var feature=w.registryAccess().lookupOrThrow(Registries.FEATURE).getOptional(Terrain.key("ore_"+ore.name)).orElse(null);
        if(!(feature instanceof OreFeature target))return;
        var generator=w.getChunkSource().getGenerator();var random=RandomSource.create(seed);
        var touched=new LongArrayList();
        var watched=new ArrayList<BlockReplacement>(target.targetStates().size());
        for(var step:target.targetStates())watched.add(BlockReplacement.replace(new Watch(step.target(),touched),step.state()));
        var vein=new OreFeature(watched,target.size(),target.discardChanceOnAirExposure());
        ore.sample(w,random,start,extra,p->vein.place(w,generator,random,p));
        var chunks=w.getChunkSource();
        LevelChunk last=null;
        for(int i=0;i<touched.size();i++){
            var p=BlockPos.of(touched.getLong(i));
            var owner=chunks.getChunkNow(p.getX()>>4,p.getZ()>>4);
            if(owner==null)continue;
            if(owner!=last){owner.markUnsaved();last=owner;}
            chunks.blockChanged(p);
        }
    }
    private static void iridium(ServerLevel w,BlockPos start,long seed,boolean large){
        var type=Terrain.key("ore_iridium_"+(large?"large":"small"));
        if(!(w.registryAccess().lookupOrThrow(Registries.FEATURE).getOptional(type).orElse(null) instanceof ScatteredOreFeature feature))return;
        var random=RandomSource.create(seed);
        int x=random.nextInt(16),z=random.nextInt(16);
        int y=w.getMinY()+8+(large?random.nextInt(9)+random.nextInt(9):random.nextInt(112));
        if(y<=w.getMaxY())feature.place(w,w.getChunkSource().getGenerator(),random,start.offset(x,y,z));
    }
}