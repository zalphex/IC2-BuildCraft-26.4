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

final class ScanChecks {
    static void blocks(GameTestHelper h){
        var rng=new Random(-8642025);
        var origin=new BlockPos(-79,-60,-5);
        for(int i=0;i<384;i++){
            int width=i%7==0?1:1+rng.nextInt(35);
            int depth=i%9==0?1:1+rng.nextInt(29);
            var box=new Area(origin,origin.offset(width-1,8,depth-1));
            int volume=(int)box.volume();
            int lo=rng.nextInt(volume);
            int hi=lo+1+rng.nextInt(Math.min(900,volume-lo));
            var pass=new ScanTrail.Pass(lo,hi,0);
            var cuboids=new ArrayList<Area>();pass.cuboids(box,cuboids::add);
            h.assertTrue(cuboids.size()>=1&&cuboids.size()<=5,"scan partition count");
            var expected=new HashSet<BlockPos>();
            for(int j=lo;j<hi;j++)expected.add(Snapshot.Scan.point(box,j));
            for(var c:cuboids)for(int j=0;j<c.volume();j++){
                var pos=c.at(j);
                h.assertTrue(expected.remove(pos),"wrong cell or overlap: "+pos);
            }
            h.assertTrue(expected.isEmpty(),"missing visited cells");
        }
        h.succeed();
    }
    static void ages(GameTestHelper h){
        var trail=new ScanTrail();
        int cells=5354;long[] times=new long[cells];Arrays.fill(times,-90);
        var rng=new Random(5119L);
        for(long frame=0;frame<500;frame++){
            if(frame%7!=2&&frame%5!=1){
                int lo=rng.nextInt(cells);
                int hi=lo+1+rng.nextInt(Math.min(900,cells-lo));
                var additional=new ScanTrail.Pass(lo,hi,frame);
                trail.record(lo,hi,frame);Arrays.fill(times,lo,hi,frame);
            }
            long[] packed=trail.snapshot(frame);
            var restored=new ScanTrail();
            for(long word:packed)restored.read(word,frame+140000000,cells);
            var opacity=new int[cells];
            for(var part:restored.visible(frame+140000000)){
                for(int i=part.from();i<part.to();i++){
                    if(opacity[i]>0)throw new AssertionError("cell has two ages");
                    opacity[i]=part.opacity(frame+140000000);
                }
            }
            for(int i=0;i<cells;i++)if(opacity[i]!=Math.max(0,50+times[i]-frame))throw new AssertionError("wrong age after revisit");
            if(frame%10==0)trail=restoredAt(packed,frame,cells);
        }
        h.assertTrue(trail.visible(549).isEmpty(),"expire exactly after fifty ticks");
        trail.record(0,1,550);
        h.assertTrue(trail.visible(599).getFirst().opacity(599)==1&&trail.visible(600).isEmpty(),"last fading tick");
        h.succeed();
    }
    private static ScanTrail restoredAt(long[] packed,long time,int volume){
        var trail=new ScanTrail();
        for(long word:packed)trail.read(word,time,volume);
        return trail;
    }
}
