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

import java.nio.file.*;
import net.minecraft.world.phys.Vec3;

final class MarkerBench {
    private static volatile int sink;
    static void run(GameTestHelper h,com.sun.management.ThreadMXBean memory){
        Survey table=new Survey();
        var pos=new BlockPos(-1024,-29,511);
        for(int i=0;i<24000;i++)table.add(new BlockPos(96+(i%300)*80,36+(i&15),512+(i/300)*120),true);
        for(int x=-5;x<=5;x++)for(int z=-5;z<=5;z++)table.add(pos.offset(9*x,x-z,9*z),true);
        var eye=Vec3.atCenterOf(pos).add(0,1.58,0);
        var ray=new Vec3(1,-.8,0).normalize();
        var report=new StringBuilder("pass\tlines\tlist_ns\tlist_bytes\taim_ns\taim_bytes\n");
        var expected=table.lines(pos,96);
        var selection=table.aim(eye,ray);
        h.assertTrue(selection!=null&&expected.size()>1000,"survey workload");
        var cost=new long[11];
        var bytes=new long[11];
        for(int i=-4;i<cost.length;i++){
            long start=System.nanoTime(),base=memory.getCurrentThreadAllocatedBytes();
            var lines=table.lines(pos,96);
            long listTime=System.nanoTime()-start,listBytes=memory.getCurrentThreadAllocatedBytes()-base;
            start=System.nanoTime();base=memory.getCurrentThreadAllocatedBytes();
            var hit=table.aim(eye,ray);
            long aimTime=System.nanoTime()-start,aimBytes=memory.getCurrentThreadAllocatedBytes()-base;
            h.assertTrue(lines.equals(expected)&&hit.equals(selection),"unstable candidate order");
            sink=lines.hashCode()+hit.hashCode();
            if(i<0)continue;
            cost[i]=listTime+aimTime;
            bytes[i]=listBytes+aimBytes;
            report.append(i+"\t"+lines.size()+"\t"+listTime+"\t"+listBytes+"\t"+aimTime+"\t"+aimBytes+"\n");
        }
        Arrays.sort(cost);Arrays.sort(bytes);
        String stats="MARKER_RUN pins="+table.markers().size()+" lines="+expected.size()+" result="+sink+" time_ns="+cost[5]+" bytes="+bytes[5]+" hit="+selection;
        System.out.println(stats);
        try{Files.writeString(Path.of("marker-bench.tsv"),report+"# "+stats+"\n");}
        catch(java.io.IOException e){throw new IllegalStateException(e);}
    }
}
