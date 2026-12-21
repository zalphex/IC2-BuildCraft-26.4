package industry.check;

import industry.ic2.*;
import industry.buildcraft.*;
import static industry.ic2.Stacks.*;
import static industry.check.FactoryChecks.*;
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


import java.lang.management.ManagementFactory;
import java.nio.file.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.state.BlockState;

/** Optional throughput check, never included with the playable mods.
 * The server ticks every block naturally. A second, measured pass through
 * the real tickers separates per-type work from world and chunk processing.
 * No generated items, fuel or energy. A charged supplier will be tested in
 * the functional scenarios rather than in this idle benchmark. */
final class BenchChecks {
    static final String[] TYPES={
        "generator","semifluid_generator","macerator","compressor","electric_furnace","ore_washing_plant",
        "metal_former","canner","batbox","iron_storage_box","steel_tank","bronze_pipe_medium",
        "batch_crafter","industrial_workbench","induction_furnace","fluid_regulator",
        "buildcraft:stirling_engine","buildcraft:combustion_engine","buildcraft:stone_transport_pipe","buildcraft:stone_fluid_pipe",
        "buildcraft:stone_power_pipe","buildcraft:stone_rf_pipe","buildcraft:tank","buildcraft:distiller",
        "buildcraft:filtered_buffer","buildcraft:laser","buildcraft:autoworkbench","buildcraft:advanced_crafting_table",
        "buildcraft:assembly_table","buildcraft:flood_gate","macerator+ejector","macerator+blocked"
    };
    static final int COUNT=64, WARM=360, SAMPLES=1024;
    final com.sun.management.ThreadMXBean bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
    final long[][] elapsed=new long[TYPES.length+1][SAMPLES],memory=new long[TYPES.length+1][SAMPLES];
    long started,allocated;
    final GameTestHelper game;
    final ServerLevel level;
    final Machine[][] groups=new Machine[TYPES.length][COUNT];
    final BlockState[] states=new BlockState[TYPES.length];
    final List<BlockEntityTicker<Machine>> tickers=new ArrayList<>();
    BenchChecks(GameTestHelper h){game=h;level=h.getLevel();}
    static void start(GameTestHelper h){new BenchChecks(h).run();}
    void run(){
        if(!bean.isThreadAllocatedMemoryEnabled())bean.setThreadAllocatedMemoryEnabled(true);
        MarkerBench.run(game,bean);
        for(int i=0;i<TYPES.length;i++){
            var name=TYPES[i].split("\\+")[0];
            var key=Identifier.parse(name.contains(":")?name:"ic2:"+name);
            var state=BuiltInRegistries.BLOCK.getOptional(key).orElseThrow().defaultBlockState();
            for(int j=0;j<COUNT;j++){
                var pos=new BlockPos(1+j%8,1+j/8,1+2*i);
                game.setBlock(pos,state);
                Machine m=groups[i][j]=game.getBlockEntity(pos,Machine.class);
                if(TYPES[i].endsWith("+ejector"))m.setItem(UPGRADE,stack("ejector_upgrade"));
                if(TYPES[i].endsWith("+blocked")){
                    m.setItem(INPUT,new ItemStack(Items.RAW_COPPER,64));
                    m.setItem(OUT,new ItemStack(Items.COPPER_INGOT,64));
                }
            }
        }
        game.runAfterDelay(20,this::sample);
    }
    @SuppressWarnings("unchecked") void sample(){
        for(int i=0;i<TYPES.length;i++){
            var m=groups[i][0];states[i]=m.getBlockState();
            tickers.add(states[i].getTicker(level,(net.minecraft.world.level.block.entity.BlockEntityType<Machine>)m.getType()));
        }
        cycle(0);
    }
    void cycle(int tick){
        int index=Math.max(tick-WARM,0);
        long now=System.nanoTime();
        elapsed[TYPES.length][index]=now-started;
        memory[TYPES.length][index]=bean.getCurrentThreadAllocatedBytes()-allocated;
        for(int j=0;j<TYPES.length;j++){
            int i=(j+tick)%TYPES.length;
            BlockEntityTicker<Machine> ticker=tickers.get(i);
            if(ticker==null)continue;
            var state=states[i];var data=groups[i];
            long low=bean.getCurrentThreadAllocatedBytes(),ns=System.nanoTime();
            for(Machine m:data)ticker.tick(level,m.getBlockPos(),state,m);
            elapsed[i][index]=System.nanoTime()-ns;
            memory[i][index]=bean.getCurrentThreadAllocatedBytes()-low;
        }
        if(tick+1==WARM+SAMPLES){report();return;}
        game.runAfterDelay(1,()->cycle(tick+1));
        allocated=bean.getCurrentThreadAllocatedBytes();started=System.nanoTime();
    }
    void report(){
        StringBuilder out=new StringBuilder("group\tblocks\tsamples\tmedian_ns\tp95_ns\tbytes_per_tick\n");
        for(int i=0;i<=TYPES.length;i++){
            boolean whole=i==TYPES.length;
            if(!whole)for(var m:groups[i])game.assertTrue(!m.isRemoved()&&level.getBlockEntity(m.getBlockPos())==m&&m.energy()==0&&!m.running(),"idle "+TYPES[i]);
            long[] e=elapsed[i];Arrays.sort(e);
            out.append(whole?"server":TYPES[i]).append('\t').append(whole?COUNT*TYPES.length:COUNT).append('\t').append(SAMPLES)
                .append('\t').append(e[SAMPLES/2]).append('\t').append(e[SAMPLES*95/100]).append('\t').append(Arrays.stream(memory[i]).sum()/SAMPLES).append('\n');
        }
        try{Files.writeString(Path.of("factory-load.tsv"),out);}
        catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
        game.succeed();
    }
}
