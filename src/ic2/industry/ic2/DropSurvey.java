package industry.ic2;


import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.util.Util;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.saveddata.*;
import net.minecraft.world.level.storage.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Calibrates UU by actually decorating independent samples with the world's own generator and seed.
 * The scratch world never enters the dimension map, ticks players or shares save storage.
 */
public final class DropSurvey {
    private static final org.slf4j.Logger LOG=com.mojang.logging.LogUtils.getLogger();
    private static final Map<MinecraftServer,Job> RUNNING=new IdentityHashMap<>();
    private static final SavedDataType<Calibration> DATA=new SavedDataType<>(
        Identifier.fromNamespaceAndPath("ic2","uu_world_scan"),Calibration::new,
        CompoundTag.CODEC.xmap(Calibration::new,Calibration::save));
    private static final class Calibration extends SavedData {
        Map<String,Double> values=Map.of();
        Calibration(){}
        Calibration(CompoundTag root){
            var map=new HashMap<String,Double>();
            for(var key:root.keySet()){
                double n=root.getDoubleOr(key,0);
                if(n>0&&Double.isFinite(n)&&Identifier.tryParse(key)!=null)map.put(key,n);
            }
            values=Map.copyOf(map);
        }
        CompoundTag save(){
            var out=new CompoundTag();values.forEach(out::putDouble);return out;
        }
    }
    private static Calibration table(ServerLevel w){return w.getServer().getDataStorage().computeIfAbsent(DATA);}
    public static Map<String,Double> values(ServerLevel w){return table(w).values;}
    private static void set(ServerLevel w,Map<String,Double> values){
        var config=table(w);config.values=Map.copyOf(values);config.setDirty();MatterIndex.refresh(w);
    }
    public static boolean reset(ServerLevel w){
        if(RUNNING.containsKey(w.getServer()))return false;
        set(w,Map.of());return true;
    }
    public record Summary(int areas,int total,long blocks,int materials,long reference,boolean cancelled,String error) {}
    public static Summary status(ServerLevel w){
        var job=RUNNING.get(w.getServer());
        return job==null?null:job.report();
    }
    public static boolean cancel(ServerLevel w){
        var job=RUNNING.get(w.getServer());if(job==null)return false;
        job.cancelled=true;return true;
    }
    public static boolean start(ServerLevel w,int areas,boolean apply,Consumer<Summary> done){
        if(areas<1||areas>4096||RUNNING.containsKey(w.getServer()))return false;
        RUNNING.put(w.getServer(),new Job(w,areas,apply,done));return true;
    }
    static void register(){
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e)->{
            var server=e.getServer();var job=RUNNING.get(server);
            if(job==null)return;
            try{
                if(!job.step())return;
            }catch(RuntimeException|IOException ex){
                LOG.error("Error running the IC2 world survey",ex);job.error=ex.toString();
            }
            RUNNING.remove(server);job.finish();
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e)->{
            var job=RUNNING.remove(e.getServer());
            if(job!=null){job.cancelled=true;job.finish();}
        });
    }
    private static final class Sample implements AutoCloseable {
        private final Path folder;
        private final LevelStorageSource.LevelStorageAccess storage;
        private final ServerLevel level;
        Sample(ServerLevel parent)throws IOException{
            var server=parent.getServer();
            var data=server.getWorldData();
            var props=new PrimaryLevelData(data.getLevelSettings().copy(),
                data.isFlatWorld()?PrimaryLevelData.SpecialWorldProperty.FLAT:
                data.isDebugWorld()?PrimaryLevelData.SpecialWorldProperty.DEBUG:PrimaryLevelData.SpecialWorldProperty.NONE,
                data.worldGenSettingsLifecycle());
            var stem=new LevelStem(parent.dimensionTypeRegistration(),parent.getChunkSource().getGenerator(),OptionalLong.of(parent.getSeed()));
            var base=server.getServerDirectory().toAbsolutePath().normalize();
            folder=Files.createTempDirectory(base,"ic2-survey-").toRealPath();
            if(!folder.getParent().equals(base.toRealPath()))throw new IOException("Unexpected temporary directory");
            storage=LevelStorageSource.createDefault(folder).createAccess("sample");
            try{
                level=new ServerLevel(server,Util.backgroundExecutor(),storage,props,parent.dimension(),stem,List.of(),false);
            }catch(RuntimeException ex){clean();throw ex;}
        }
        CompletableFuture<ChunkResult<ChunkAccess>> generate(int x,int z){
            var chunks=level.getChunkSource();
            // The main-thread overload waits synchronously. An off-thread request schedules on the
            // sample cache's main executor, which is pumped with a bounded time slice in Job.step.
            return CompletableFuture.completedFuture(0).thenComposeAsync(ignored->
                chunks.getChunkFuture(x,z,ChunkStatus.FEATURES,true),Util.backgroundExecutor());
        }
        private void clean()throws IOException{
            var path=storage.getLevelDirectory().path();
            if(!path.toRealPath().equals(folder.resolve("sample"))||!folder.getFileName().toString().startsWith("ic2-survey-")){
                storage.safeClose();throw new IOException("Invalid temporary world path");
            }
            storage.deleteLevel();
            Files.deleteIfExists(folder);
        }
        @Override public void close()throws IOException{
            try{level.close();}finally{clean();}
        }
    }
    private record Yield(String id,int amount){}
    private static final class Typical {
        private List<Yield> first;
        private int seen;
        private Yield[] fixed;
        void note(List<Yield> drops){
            if(seen<0)return;
            if(first==null)first=List.copyOf(drops);
            if(!first.equals(drops)){first=null;seen=-1;}
            else if(++seen>=1000)fixed=first.toArray(Yield[]::new);
        }
    }
    private static final class Job {
        private final ServerLevel parent;
        private final int total;
        private final boolean apply;
        private final Consumer<Summary> done;
        private final Random rng=new Random();
        private final Map<BlockState,Typical> known=new IdentityHashMap<>();
        private final Map<String,Long> counts=new HashMap<>();
        private final List<CompletableFuture<ChunkResult<ChunkAccess>>> pending=new ArrayList<>(4);
        private final BlockPos.MutableBlockPos at=new BlockPos.MutableBlockPos();
        private final ItemStack tool=new ItemStack(Items.DIAMOND_PICKAXE);
        private int step,chunk,cell;
        private long blocks,nextProgress;
        private boolean cancelled;
        private String error="";
        private Sample sample;
        Job(ServerLevel parent,int total,boolean apply,Consumer<Summary> done){
            this.parent=parent;this.total=total;this.apply=apply;this.done=done;
        }
        private long reference(){
            return Math.max(counts.getOrDefault("minecraft:cobblestone",0L),counts.getOrDefault("minecraft:netherrack",0L));
        }
        Summary report(){return new Summary(step,total,blocks,counts.size(),reference(),cancelled,error);}
        private void tally(BlockState state){
            var typical=known.computeIfAbsent(state,k->new Typical());
            if(typical.fixed!=null){
                for(var y:typical.fixed)counts.merge(y.id(),(long)y.amount(),Long::sum);
                return;
            }
            List<Yield> drops=typical.seen<0?null:new ArrayList<>();
            for(var item:Block.getDrops(state,sample.level,at,null,null,tool)){
                if(item.isEmpty())continue;
                String id=Stacks.id(item);counts.merge(id,(long)item.getCount(),Long::sum);
                if(drops!=null)drops.add(new Yield(id,item.getCount()));
            }
            if(drops!=null)typical.note(drops);
        }
        private boolean read(ChunkAccess c,long end){
            var base=c.getPos();
            var sections=c.getSections();
            while(cell<sections.length*4096){
                var section=sections[cell>>12];
                if(section.hasOnlyAir()){cell=(cell|4095)+1;continue;}
                int x=cell&15,z=(cell>>4)&15,y=cell>>8;
                var state=section.getBlockState(x,y&15,z);
                if(!state.isAir()){
                    blocks++;
                    at.set(base.getMinBlockX()+x,c.getMinY()+y,base.getMinBlockZ()+z);
                    if(!(state.getBlock() instanceof LiquidBlock))tally(state);
                }
                if((++cell&255)==0&&System.nanoTime()>=end)return false;
            }
            cell=0;return true;
        }
        private boolean step()throws IOException{
            if(cancelled&&(sample==null||pending.isEmpty()))return true;
            if(sample==null)sample=new Sample(parent);
            var cache=sample.level.getChunkSource();
            if(pending.isEmpty()){
                // The four interior chunks of the original 5x5 sample. Modern feature generation
                // schedules its own dependency neighbourhood around these chunks.
                int x=rng.nextInt(50000)-24999,z=rng.nextInt(50000)-24999;
                for(int dx=0;dx<2;dx++)for(int dz=0;dz<2;dz++)pending.add(sample.generate(x+dx,z+dz));
            }
            long end=System.nanoTime()+3_000_000;
            while(System.nanoTime()<end&&cache.pollTask()){}
            for(var f:pending)if(!f.isDone())return false;
            if(cancelled)return true;
            if(System.nanoTime()>=end)return false;
            while(chunk<4){
                var result=pending.get(chunk).join();
                if(!result.isSuccess())throw new IOException(result.getError());
                if(!read(result.orElseThrow(IllegalStateException::new),end))return false;
                chunk++;
            }
            pending.clear();chunk=0;step++;
            if(System.nanoTime()>=nextProgress){
                LOG.info("IC2 world survey, {} of {} areas, {} blocks",step,total,blocks);
                nextProgress=System.nanoTime()+10_000_000_000L;
            }
            if(step==total)return true;
            for(int i=0;i<3;i++)cache.tick(()->System.nanoTime()<end,false);
            if(step%16==0)close();
            return false;
        }
        private void close()throws IOException{
            var cur=sample;sample=null;
            if(cur==null)return;
            // Shutdown and error paths can bypass step(). Never close the cache while a
            // background request can still enqueue generation against its storage.
            try{
                if(!pending.isEmpty()){
                    var completed=CompletableFuture.allOf(pending.toArray(CompletableFuture[]::new));
                    var cache=cur.level.getChunkSource();
                    while(!completed.isDone())
                        if(!cache.pollTask())java.util.concurrent.locks.LockSupport.parkNanos(100000);
                    pending.clear();
                }
            }finally{cur.close();}
        }
        void finish(){
            try{
                close();
                if(!cancelled&&error.isEmpty()&&step==total){
                    long reference=reference();
                    if(reference==0)error="No cobblestone or netherrack";
                    else if(apply){
                        var values=new TreeMap<String,Double>();
                        counts.forEach((key,n)->values.put(key,(double)reference/n));
                        set(parent,values);
                        counts.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).forEach(e->
                            LOG.info("IC2 world survey, {} × {}, {} UU per item",e.getValue(),e.getKey(),values.get(e.getKey())));
                    }
                }
            }catch(IOException|RuntimeException ex){LOG.error("Closing IC2 world survey",ex);error=ex.toString();}
            if(done!=null)done.accept(report());
        }
    }
    private DropSurvey(){}
}
