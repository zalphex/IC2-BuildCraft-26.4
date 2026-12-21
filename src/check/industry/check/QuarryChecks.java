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
import static net.minecraft.core.Direction.*;
import static industry.buildcraft.Station.MJ;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.*;

final class QuarryChecks {
    static Quarry quarry(GameTestHelper h){
        var m=SurveyChecks.mark(h,3,1,2,false);SurveyChecks.mark(h,7,1,2,false);SurveyChecks.mark(h,3,1,6,false);
        Survey.get(h.getLevel()).manual(m.getBlockPos());
        for(int x=4;x<=6;x++)for(int z=3;z<=5;z++)h.setBlock(x,0,z,Blocks.BEDROCK);
        h.setBlock(1,1,2,Blocks.CHEST);
        var q=(Quarry)bc(h,2,1,2,"quarry",WEST);q.placed(null,ItemStack.EMPTY);
        h.assertTrue(q.edges().size()==44&&q.frame().equals(new Area(m.getBlockPos(),m.getBlockPos().offset(4,4,4)))&&m.isRemoved(),"5x5x5 landmark frame, got "+q.frame()+" "+q.edges().size());
        h.assertTrue(q.mine().min().getY()==h.getLevel().getMinY(),"world floor");return q;
    }
    static void sweep(GameTestHelper h){
        var rng=new Random(21881);
        for(int k=0;k<64;k++){
            var p=new BlockPos(rng.nextInt(45)-20,-40,rng.nextInt(45)-20);
            var box=new Area(p,p.offset(k%7,3+k%2,k/8));var path=new Sweep(box,p);
            for(int i=0;i<box.volume();i++){
                var a=path.at(i);
                h.assertTrue(path.index(a)==i&&box.contains(a),"sweep map");
                if(i>0)h.assertTrue(path.at(i-1).distManhattan(a)==1,"continuous");
            }
        }
        var q=(Quarry)bc(h,4,1,4,"quarry",SOUTH);q.placed(null,ItemStack.EMPTY);
        h.assertTrue(q.frame().dimensions().equals("11 × 5 × 11")&&q.frame().max().getZ()==q.getBlockPos().getZ()-1,"default behind");
        h.succeed();
    }
    static void partial(GameTestHelper h){
        var q=quarry(h);
        h.runAfterDelay(3,()->{
            h.assertTrue(q.held()==0&&q.task()==Quarry.Task.FRAME&&q.paid()==0,"no idle loading");
            q.accept(12*MJ,false);
            h.runAfterDelay(4,()->{
                h.assertTrue(q.targetCost()==24*MJ&&q.paid()>0&&q.paid()<12*MJ&&q.paid()+q.micro()==12*MJ,"pressure-dependent partial frame "+q.paid());
                var loaded=(Quarry)restore(h,q);
                h.assertTrue(q.frame().equals(loaded.frame())&&q.target().equals(loaded.target())&&q.paid()==loaded.paid()&&q.micro()==loaded.micro(),"task persistence");
                q.accept(12*MJ,false);
                h.runAfterDelay(155,()->{
                    var w=h.getLevel();var edges=q.edges();
                    long count=edges.stream().filter(p->w.getBlockState(p).is(BuildCraft.block("frame"))).count();
                    h.assertTrue(count==1&&q.micro()==0&&q.paid()==0&&q.held()==0,"one frame after 24 MJ and release "+count+" "+q.micro()+" "+q.paid()+" "+q.held());
                    w.removeBlock(q.getBlockPos(),false);
                    h.assertTrue(edges.stream().noneMatch(p->w.getBlockState(p).is(BuildCraft.block("frame"))),"frame cleanup");
                    h.succeed();
                });
            });
        });
    }
    static void process(GameTestHelper h){
        var q=quarry(h);var w=h.getLevel();
        h.setBlock(6,0,3,Blocks.STONE);h.setBlock(4,0,5,Blocks.DIAMOND_ORE);
        h.setBlock(5,2,5,Blocks.DIRT);
        q.accept(24000*MJ,false);
        h.runAfterDelay(30,()->{
            var chest=h.getBlockEntity(new BlockPos(1,1,2),ChestBlockEntity.class);
            h.assertTrue(q.edges().stream().allMatch(p->w.getBlockState(p).is(BuildCraft.block("frame"))),"frame built");
            h.assertTrue(q.drill()!=null&&q.complete()&&chest.countItem(Items.COBBLESTONE)==1&&chest.countItem(Items.DIAMOND)==1&&chest.countItem(Items.DIRT)==0,
                "frame clearance discarded, mine delivered "+q.status().getString()+" "+chest.getItem(0)+" "+chest.getItem(1));
            h.assertTrue(q.held()>=1&&ActiveChunks.heldByCenter(w,q.getBlockPos())==9,"area and perimeter");
            var boxes=q.collision();var box=boxes.getLast().bounds().deflate(.05);
            h.assertTrue(boxes.size()==3&&!w.getEntityCollisions(null,box).isEmpty(),"moving gantry collisions");
            h.setBlock(4,0,5,Blocks.DIRT);
            h.assertTrue(!q.complete(),"new block rewinds drill");
            h.runAfterDelay(6,()->{
                h.assertTrue(chest.countItem(Items.DIRT)==1&&q.complete(),"revisit");
                var frame=q.edges().get(6);w.removeBlock(frame,false);
                h.runAfterDelay(5,()->{
                    h.assertTrue(w.getBlockState(frame).is(BuildCraft.block("frame")),"repair");
                    w.removeBlock(q.getBlockPos(),false);
                    h.assertTrue(w.getEntityCollisions(null,box).isEmpty()&&q.held()==0,"no phantom collisions or tickets");h.succeed();
                });
            });
        });
    }
    static void obstruction(GameTestHelper h){
        var q=quarry(h);h.setBlock(4,2,4,Blocks.BEDROCK);q.accept(24000*MJ,false);
        h.runAfterDelay(8,()->{
            h.assertTrue(q.micro()==24000*MJ&&q.blocked()&&q.drill()==null,"bedrock cannot be cleared");
            h.setBlock(4,2,4,Blocks.AIR);
            h.runAfterDelay(25,()->{
                h.assertTrue(!q.blocked()&&q.micro()<24000*MJ&&q.complete(),"unblocked");h.succeed();
            });
        });
    }
    static void depth(GameTestHelper h){
        var w=h.getLevel();var p=new BlockPos(-23539,-23,-23493);
        w.setChunkForced(p.getX()>>4,p.getZ()>>4,true);w.getChunk(p);await(h,p);
    }
    static void await(GameTestHelper h,BlockPos p){
        var w=h.getLevel();int cx=p.getX()>>4,cz=p.getZ()>>4;
        if(!w.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(p))){h.runAfterDelay(1,()->await(h,p));return;}
        var a=p.east();var b=a.east(34);var c=a.south(4);
        // The generated terrain in this test dimension is solid below Y=0. Isolate a dry gallery for one ore.
        for(int x=-2;x<=35;x++)for(int z=-1;z<=5;z++){
            w.setBlock(a.offset(x,5,z),Blocks.STONE.defaultBlockState(),2);
            for(int y=-1;y<5;y++)w.setBlock(a.offset(x,y,z),x==-2||x==35||z==-1||z==5?Blocks.STONE.defaultBlockState():Blocks.AIR.defaultBlockState(),2);
        }
        for(var mark:List.of(a,b,c)){
            w.setBlockAndUpdate(mark.below(),Blocks.STONE.defaultBlockState());
            w.setBlockAndUpdate(mark,BuildCraft.block("landmark").defaultBlockState().setValue(BlockStateProperties.FACING,UP));
            ((Marker)w.getBlockEntity(mark)).placed(null,ItemStack.EMPTY);
        }
        Survey.get(w).manual(a);
        for(int x=1;x<34;x++)for(int z=1;z<4;z++)w.setBlockAndUpdate(a.offset(x,-2,z),Blocks.BEDROCK.defaultBlockState());
        var ore=b.offset(-1,-1,1);w.setBlockAndUpdate(ore,Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState());
        w.setBlockAndUpdate(p.west(),Blocks.CHEST.defaultBlockState());
        w.setBlockAndUpdate(p,BuildCraft.block("quarry").defaultBlockState().setValue(BlockStateProperties.FACING,WEST));
        var q=(Quarry)w.getBlockEntity(p);q.placed(null,ItemStack.EMPTY);
        h.assertTrue(q.frame().width()==35&&q.frame().min().getY()==-23,"wide negative");q.accept(24000*MJ,false);
        h.runAfterDelay(16,()->{
            h.assertTrue(q.held()>=4&&ActiveChunks.heldByCenter(w,p)==9,"outer frame chunks "+q.held());
            w.setChunkForced(cx,cz,false);
            h.runAfterDelay(46,()->{
                var chest=(ChestBlockEntity)w.getBlockEntity(p.west());
                h.assertTrue(chest!=null&&chest.countItem(Items.DIAMOND)==1&&w.isEmptyBlock(ore)&&q.complete(),"deep quarry with no nearby player "+q.status().getString());
                w.removeBlock(p,false);h.assertTrue(q.held()==0,"ticket cleanup");h.succeed();
            });
        });
    }
}
