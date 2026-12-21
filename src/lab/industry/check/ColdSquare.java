package industry.check;

import industry.ic2.*;
import static industry.ic2.Stacks.*;
import static industry.ic2.IndustrialMachine.*;
import static industry.check.IndustrialChecks.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.nio.file.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** Separate game directory, a remote generator, and a radius of four for stressing cold terrain.
 * Time the post-tick event separately from asynchronous world generation and saving. */
final class ColdSquare {
    private static final int X=7211,Z=-8120;
    private static final BlockPos HOME=new BlockPos(X*16+8,80,Z*16+8);
    private final GameTestHelper h;
    private final ServerLevel level;
    private final List<Long> samples=new ArrayList<>();
    private boolean running,deferred;
    private long before,start;
    private int cold;
    private IndustrialMachine store;
    private final StringBuilder trace=new StringBuilder("tick\tpost_ns\towned\tfull\tticking\n");
    ColdSquare(GameTestHelper h){this.h=h;level=h.getLevel();}
    static void load(GameTestHelper h){
        var run=new ColdSquare(h);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST,run::first);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,run::last);
        run.level.setChunkForced(X,Z,true);
        run.level.getChunk(X,Z);
        run.prepare();
    }
    private void first(LevelTickEvent.Post e){if(running&&e.getLevel()==level)before=System.nanoTime();}
    private int full(){
        int n=0;var source=level.getChunkSource();
        for(int x=X-4;x<=X+4;x++)for(int z=Z-4;z<=Z+4;z++)if(source.getChunkNow(x,z)!=null)n++;
        return n;
    }
    private int hot(){
        int n=0;
        for(int x=X-4;x<=X+4;x++)for(int z=Z-4;z<=Z+4;z++)if(level.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(x,z)))n++;
        return n;
    }
    private void last(LevelTickEvent.Post e){
        if(!running||before==0||e.getLevel()!=level)return;
        long cost=System.nanoTime()-before;before=0;
        samples.add(cost);
        int owned=ActiveChunks.heldByCenter(level,HOME);
        int ticking=hot();
        trace.append(samples.size()).append('\t').append(cost).append('\t').append(owned).append('\t').append(full()).append('\t').append(ticking).append('\n');
        if(samples.size()==1)deferred=owned<81&&ActiveChunks.preparing(level)<=2;
        // Unthrottled tests can simulate over 20 minutes in a second. Avoid exhausting fuel.
        if(samples.size()%16000==0)((Machine)level.getBlockEntity(HOME)).setItem(0,new ItemStack(Items.COAL,64));
        if(samples.size()==3)level.setChunkForced(X,Z,false);
        if(owned==81&&ticking==81){
            running=false;
            long elapsed=System.nanoTime()-start;
            var costs=samples.stream().mapToLong(Long::longValue).sorted().toArray();
            long sum=Arrays.stream(costs).sum();
            long over=Arrays.stream(costs).filter(v->v>50000000L).count();
            String info=String.format(Locale.ROOT,"COLD_SQUARE cold=%d ticks=%d elapsed_ms=%.2f post_ms=%.2f max_ms=%.2f over50=%d",cold,costs.length,elapsed/1e6,sum/1e6,costs[costs.length-1]/1e6,over);
            System.out.println(info);
            try{Files.writeString(Path.of("cold.tsv"),trace+"# "+info+"\n");}
            catch(java.io.IOException ex){throw new IllegalStateException(ex);}
            int initial=store.energy();
            h.runAfterDelay(12,()->{
                h.assertTrue(deferred,"must defer unloaded chunks");
                h.assertTrue(initial>0&&store.energy()>initial&&!level.getForceLoadedChunks().contains(ChunkPos.pack(HOME)),"no player or vanilla ticket");
                level.removeBlock(HOME,false);level.removeBlock(HOME.east(),false);
                h.runAfterDelay(3,()->{
                    h.assertTrue(ActiveChunks.heldByCenter(level,HOME)==0&&ActiveChunks.preparing(level)==0,"cleanup");
                    var original=Set.copyOf(level.getForceLoadedChunks());
                    long a=ChunkPos.pack(X+200,Z),b=ChunkPos.pack(X+202,Z),c=ChunkPos.pack(X+204,Z);
                    for(long code:new long[]{a,a,b,c})
                        h.assertTrue(!ActiveChunks.prepare(level,code),"unprepared terrain must be deferred");
                    h.assertTrue(ActiveChunks.preparing(level)==2,"shared limit and deduplicated requests");
                    h.runAfterDelay(4,()->{
                        h.assertTrue(ActiveChunks.preparing(level)==0,"abandoned staging request: "+ActiveChunks.preparing(level));
                        h.assertTrue(original.equals(level.getForceLoadedChunks()),"other forceload tickets changed");
                        System.out.println("COLD_CLEANUP kept "+original.size()+" unrelated /forceload requests");
                        h.succeed();
                    });
                });
            });
        }
    }
    private void prepare(){
        if(!level.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(HOME))){
            h.runAfterDelay(1,this::prepare);return;
        }
        level.setBlockAndUpdate(HOME,((net.minecraft.world.item.BlockItem)ic("generator")).getBlock().defaultBlockState());
        level.setBlockAndUpdate(HOME.east(),((net.minecraft.world.item.BlockItem)ic("mfsu")).getBlock().defaultBlockState());
        store=(IndustrialMachine)level.getBlockEntity(HOME.east());
        ((Machine)level.getBlockEntity(HOME)).setItem(0,new ItemStack(Items.COAL,64));
        cold=81-full();
        h.assertTrue(cold>=40,"cold environment expected, only "+cold+" pending");
        System.out.println("COLD_READY "+h.getTick());
        start=System.nanoTime();running=true;
    }
}
