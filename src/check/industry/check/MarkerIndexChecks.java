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

import net.minecraft.world.phys.Vec3;

final class MarkerIndexChecks {
    static void leases(GameTestHelper h){
        var level=h.getLevel();
        var boxes=new Regions();
        var a=h.absolutePos(new BlockPos(4,2,4));var uid=UUID.randomUUID();
        var v=boxes.add(a);var other=boxes.add(a.east(3));
        h.assertTrue(v.start(uid,a,2)&&!other.start(uid,other.area().min(),2),"one region per editor");
        var reloaded=new Regions(boxes.save());
        var first=reloaded.get(v.id);
        h.assertTrue(reloaded.editingBy(uid)==first&&first.finish(uid,true)&&reloaded.editingBy(uid)==null,"restore and cancel edit");
        var f=bc(h,3,2,4,"filler",Direction.WEST);
        var g=bc(h,5,2,4,"architect_table",Direction.EAST);
        h.assertTrue(first.install(6)&&first.acquire(f,true,true)&&first.acquire(g,false,false),"concurrent machine locks");
        var tag=reloaded.save();
        var remote=new BlockPos(-124500,81,186543);
        for(var row:tag.getListOrEmpty("Volumes"))if(row instanceof net.minecraft.nbt.CompoundTag x){
            var list=x.getListOrEmpty("Locks");if(list.size()!=2)continue;
            var extra=list.getCompoundOrEmpty(1).copy();
            extra.putLong("At",remote.asLong());list.add(extra);
        }
        var copy=new Regions(tag);
        var area=copy.get(v.id);
        h.assertTrue(area.locked()&&area.reserved()&&area.usedBy(remote),"persistent claims");
        h.setBlock(new BlockPos(3,2,4),Blocks.STONE);
        validate(h,copy,area,g.getBlockPos(),remote);
    }
    private static void validate(GameTestHelper h,Regions boxes,Regions.Volume area,BlockPos remain,BlockPos far){
        var w=h.getLevel();boxes.tick(w);
        if((w.getGameTime()&15)!=0){
            h.runAfterDelay(1,()->validate(h,boxes,area,remain,far));return;
        }
        h.assertTrue(!area.writing()&&!area.reserved()&&area.locked()&&area.usedBy(remain)&&area.usedBy(far),"only stale lock cleared");
        h.assertTrue(w.getChunkSource().getChunkNow(far.getX()>>4,far.getZ()>>4)==null,"checking lease must not load terrain");
        area.release(remain);
        h.assertTrue(area.locked()&&area.detach(),"remote read lock");
        area.release(far);boxes.tick(w);
        h.assertTrue(!area.locked()&&boxes.remove(area),"discard empty claim");
        h.succeed();
    }
    private static List<Survey.Line> full(Survey s,BlockPos origin,int range){
        var result=new ArrayList<Survey.Line>();
        long r2=(long)range*range;
        for(var a:s.markers())if(a.distSqr(origin)<=r2)
            for(var b:s.markers())if((a.asLong()<b.asLong()||b.distSqr(origin)>r2)&&(s.valid(a,b)||s.valid(b,a)))
                result.add(new Survey.Line(a,b,true));
        return result;
    }
    private static Survey.Line.Hit reference(Survey.Line line,Vec3 eye,Vec3 look){
        Vec3 from=Vec3.atCenterOf(line.a()),delta=Vec3.atCenterOf(line.b()).subtract(from);
        Vec3 ray=look.normalize();
        double lo=0,hi=1,span=.5,distance=0,separation=0;
        for(int i=0;i<10;i++){
            var l=from.add(delta.scale(lo)).subtract(eye);
            var r=from.add(delta.scale(hi)).subtract(eye);
            double x=l.subtract(ray.scale(l.dot(ray))).lengthSqr();
            double y=r.subtract(ray.scale(r.dot(ray))).lengthSqr();
            if(x<y){distance=l.length();separation=x;hi-=span;}
            else{distance=r.length();separation=y;lo+=span;}
            span*=.5;
        }
        return new Survey.Line.Hit(distance,Math.sqrt(Math.max(0,separation)));
    }
    private static Survey.Line ray(List<Survey.Line> all,Vec3 eye,Vec3 direction){
        Survey.Line.Hit nearest=null;
        Survey.Line chosen=null;
        for(var line:all){
            var hit=reference(line,eye,direction);
            if(!hit.equals(line.hit(eye,direction)))throw new AssertionError("marker distance changed");
            if(hit.near()&&(nearest==null||hit.compareTo(nearest)<0)){
                chosen=line;
                nearest=hit;
            }
        }
        return chosen;
    }
    static void stress(GameTestHelper h){
        var s=new Survey();
        var random=new Random(987654321L);
        var origin=new BlockPos(-129,-31,63);
        for(int i=0;i<3200;i++)s.add(new BlockPos(-220000+i*60,10,-440),true);
        var pins=new ArrayList<BlockPos>();
        for(int i=0;i<128;i++){
            var p=origin.offset(random.nextInt(241)-120,random.nextInt(55)-27,random.nextInt(241)-120);
            s.add(p,true);pins.add(p);
        }
        var a=origin.north(3);
        var b=a.east(4);
        var c=b.south(2);
        var d=origin.west(17);
        var e=d.west(64);
        var far=e.west();
        for(var point:List.of(a,b,c,d,e,far))s.add(point,true);
        h.assertTrue(s.connect(a,b)&&s.connect(b,c)&&s.connect(c,a)&&s.chain(a).loop(),"closed route");
        h.assertTrue(s.candidates(d).contains(e)&&!s.candidates(d).contains(far),"64 inclusive, 65 excluded");
        h.assertTrue(s.lines(origin,20).contains(new Survey.Line(d,e,true)),"outside endpoint");
        h.assertTrue(s.lines(origin,20,0).isEmpty(),"empty packet budget");
        int hits=0;
        for(int k=0;k<8;k++){
            if(k==2){s.remove(a);s.add(a,true);s.reverse(b);}
            if(k==3||k==6)s=new Survey(s.save());
            if(k==5){s.remove(d);s.add(d,true);s.remove(e);}
            for(int j=0;j<21;j++)s.connect(pins.get(random.nextInt(pins.size())),pins.get(random.nextInt(pins.size())));
            var p=origin.offset(k-4,2,k%9);
            int range=69;
            var expected=full(s,p,range);
            var actual=s.lines(p,range);
            h.assertTrue(expected.size()>40&&actual.equals(expected),"all edges and order "+k+" got "+actual.size()+"/"+expected.size());
            h.assertTrue(s.lines(p,range,33).equals(expected.subList(0,33)),"packet prefix");
            var eye=Vec3.atCenterOf(p);
            for(int j=0;j<8;j++){
                var direction=new Vec3(random.nextDouble()-.5,random.nextDouble()-.5,random.nextDouble()-.5).normalize();
                var hit=ray(expected,eye,direction);
                if(hit!=null)hits++;
                h.assertTrue(Objects.equals(hit,s.aim(eye,direction)),"ray mismatch "+k+"/"+j);
            }
        }
        h.assertTrue(hits>0,"at least one selectable line");
        var key=origin.east(80);s.add(key,true);s.add(key,false);
        h.assertTrue(s.candidates(key).isEmpty(),"new kind, no stale path");
        h.succeed();
    }
}
