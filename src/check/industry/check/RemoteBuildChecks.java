package industry.check;

import industry.ic2.*;
import industry.buildcraft.*;
import static industry.check.FactoryChecks.*;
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

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerLevel;
import static industry.buildcraft.Station.MJ;

final class RemoteBuildChecks {
    private static Regions.Volume volume(ServerLevel w,BlockPos a,BlockPos b){
        var box=Regions.get(w).add(a);var editor=UUID.randomUUID();
        if(!box.start(editor,a,1))throw new AssertionError("start");
        box.move(editor,Vec3.atCenterOf(b),Vec3.ZERO,w);
        if(!box.finish(editor,false)||!box.area().equals(Area.of(a,b)))throw new AssertionError("bounds");
        return box;
    }
    private static void place(ServerLevel w,BlockPos at,String name){
        w.setBlockAndUpdate(at,BuildCraft.block(name).defaultBlockState().setValue(BlockStateProperties.FACING,Direction.WEST));
        ((Station)w.getBlockEntity(at)).placed(null,ItemStack.EMPTY);
    }
    private static void setup(GameTestHelper h,BlockPos p,Runnable doTest){
        var w=h.getLevel();w.setChunkForced(p.getX()>>4,p.getZ()>>4,true);w.getChunk(p);
        ready(h,p,doTest);
    }
    private static void ready(GameTestHelper h,BlockPos p,Runnable doTest){
        if(!h.getLevel().isPositionTickingWithEntitiesLoaded(ChunkPos.pack(p))){
            h.runAfterDelay(1,()->ready(h,p,doTest));return;
        }
        doTest.run();
    }
    static void filler(GameTestHelper h){
        var w=h.getLevel();var p=new BlockPos(64814,108,64470);
        setup(h,p,()->{
            var region=volume(w,p.east(),p.east(52));
            place(w,p,"filler");var f=(Filler)w.getBlockEntity(p);
            h.assertTrue(region.locked()&&f.site().width()==52&&!w.hasChunkAt(p.east(52)),"empty far end");
            f.configure(new ShapePlan(ShapePlan.Kind.FILL));
            f.setItem(0,new ItemStack(Items.BRICKS,52));f.accept(16000*MJ,false);
            verify(h,f,region,0,0);
        });
    }
    private static void verify(GameTestHelper h,Filler f,Regions.Volume v,int time,int max){
        var w=h.getLevel();var p=f.getBlockPos();int n=Math.max(max,f.workChunks());
        if(time==20){
            h.assertTrue(ActiveChunks.heldByCenter(w,p)==9,"working square");
            w.setChunkForced(p.getX()>>4,p.getZ()>>4,false);
        }
        if(!f.done()){
            h.assertTrue(time<4300,"stalled at "+time+" "+f.leftToPlace()+" "+f.building().size()+" "+f.micro()+" "+f.workChunks());
            h.runAfterDelay(1,()->verify(h,f,v,time+1,n));return;
        }
        h.assertTrue(time>20&&n>0&&n<=4&&f.workChunks()==0&&f.getItem(0).isEmpty(),"front release, max "+n+" items "+f.getItem(0));
        for(int i=1;i<=52;i++)h.assertTrue(w.getBlockState(p.east(i)).is(Blocks.BRICKS),"gap "+i);
        h.assertTrue(f.micro()==(16000-52*53*5)*MJ,"paid Euclidean cost once: "+f.micro());
        w.removeBlock(p,false);
        h.assertTrue(!v.locked()&&Regions.get(w).remove(v),"unlock");
        h.runAfterDelay(6,()->{h.assertTrue(ActiveChunks.heldByCenter(w,p)==0,"released square");h.succeed();});
    }
    static void architect(GameTestHelper h){
        var w=h.getLevel();var p=new BlockPos(65966,131,65542);
        setup(h,p,()->{
            var region=volume(w,p.east(),p.east(96).above(5));
            place(w,p,"architect_table");var t=(Architect)w.getBlockEntity(p);
            w.setBlockAndUpdate(p.east(4),Blocks.GLASS.defaultBlockState());
            h.assertTrue(region.locked()&&!w.hasChunkAt(p.east(96)),"untouched far corner");
            t.setItem(0,bs("blueprint"));
            scanned(h,t,region,0,0);
        });
    }
    private static void scanned(GameTestHelper h,Architect t,Regions.Volume v,int time,int max){
        var w=h.getLevel();var p=t.getBlockPos();int n=Math.max(max,t.workChunks());
        if(time==3)w.setChunkForced(p.getX()>>4,p.getZ()>>4,false);
        if(t.getItem(1).isEmpty()){
            h.assertTrue(time<4300,"scan wait "+t.progress()+" "+n);
            h.runAfterDelay(1,()->scanned(h,t,v,time+1,n));return;
        }
        var copy=Plans.load(Card.keyOf(t.getItem(1)),w.registryAccess());
        h.assertTrue(n>0&&n<=7&&t.workChunks()==0&&t.getItem(0).isEmpty(),"completed scan tickets "+n);
        h.assertTrue(copy!=null&&copy.count()==576&&copy.at(new BlockPos(3,0,0)).state().is(Blocks.GLASS)&&
            copy.at(new BlockPos(95,5,0)).air(),"complete scan");
        w.removeBlock(p,false);h.assertTrue(Regions.get(w).remove(v),"unlock scanner");h.succeed();
    }
    static void oil(GameTestHelper h){
        var w=h.getLevel();var p=new BlockPos(72046,143,72454);
        setup(h,p,()->{
            var first=p.below(3);
            // 61 source blocks, an unbroken channel, and no player at the far end.
            for(int i=-1;i<=61;i++){
                var a=first.east(i);
                for(var b:List.of(a.below(),a.north(),a.south()))w.setBlock(b,Blocks.STONE.defaultBlockState(),2);
                w.setBlock(a,i<0||i>60?Blocks.STONE.defaultBlockState():BuildCraft.block("oil").defaultBlockState(),2);
            }
            h.runAfterDelay(150,()->{
                var end=first.east(60);
                h.assertTrue(!w.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(end)),"no distant worker");
                place(w,p,"pump");
                var pump=(Bore)w.getBlockEntity(p);
                pump.accept(10*MJ,false);
                pumped(h,pump,first,end,0,0);
            });
        });
    }
    private static void pumped(GameTestHelper h,Bore pump,BlockPos start,BlockPos end,int age,int max){
        var w=h.getLevel();var p=pump.getBlockPos();int n=Math.max(max,pump.workChunks());
        if(age==8)w.setChunkForced(p.getX()>>4,p.getZ()>>4,false);
        if(pump.tank(0).amount()==0||age<9){
            h.assertTrue(age<3500,"pump stalled "+pump.target()+" chunks "+pump.workChunks());
            h.runAfterDelay(1,()->pumped(h,pump,start,end,age+1,n));return;
        }
        h.assertTrue(w.getFluidState(start).isSource()&&w.getFluidState(end.west()).isSource()&&!w.getFluidState(end).isSource(),
            "reachable furthest source first, next "+pump.target()+" chunk count "+n);
        h.assertTrue(pump.micro()==0&&pump.tank(0).available("buildcraft:oil")==1000,"10 MJ for one source");
        w.removeBlock(p,false);h.assertTrue(pump.workChunks()==0,"remote drain cleanup");h.succeed();
    }
    static void cancel(GameTestHelper h){
        var w=h.getLevel();var p=new BlockPos(66702,120,66822);
        setup(h,p,()->{
            var region=volume(w,p.east(),p.east(128).south(8));
            place(w,p,"filler");var f=(Filler)w.getBlockEntity(p);
            f.configure(new ShapePlan(ShapePlan.Kind.FILL));f.setItem(0,new ItemStack(Items.BRICKS,64));
            f.accept(6000*MJ,false);
            h.runAfterDelay(16,()->{
                h.assertTrue(f.workChunks()>0&&!f.done(),"loading current segment");
                w.removeBlock(p,false);w.setChunkForced(p.getX()>>4,p.getZ()>>4,false);
                h.assertTrue(f.workChunks()==0&&Regions.get(w).remove(region),"break before completion");h.succeed();
            });
        });
    }
}
