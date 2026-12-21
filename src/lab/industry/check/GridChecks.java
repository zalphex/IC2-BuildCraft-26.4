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
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;

final class GridChecks {
    static BlockState state(String id){
        return BuiltInRegistries.BLOCK.getOptional(Identifier.parse("ic2:"+id)).orElseThrow().defaultBlockState();
    }
    private static void pulse(GameTestHelper h,BlockState cable,int cycles){
        h.setBlock(new BlockPos(2,2,2),(cycles&1)==0?cable:Blocks.AIR.defaultBlockState());
        if(cycles>1)h.runAfterDelay(1,()->pulse(h,cable,cycles-1));
    }
    static void routes(GameTestHelper h){
        var w=h.getLevel();var a=new BlockPos(2800*16+14,105,-2800*16+7);
        for(int x=2800;x<=2801;x++)w.setChunkForced(x,-2800,true);
        w.getChunk(a);w.getChunk(a.east(3));
        ready(h,a);
    }
    private static void ready(GameTestHelper h,BlockPos a){
        var w=h.getLevel();var b=a.east(3);
        if(!w.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(a))||!w.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(b))){
            h.runAfterDelay(1,()->ready(h,a));return;
        }
        w.setBlockAndUpdate(a,state("creative_generator"));
        w.setBlockAndUpdate(b,state("mfsu").setValue(BlockStateProperties.FACING,Direction.EAST));
        var source=(IndustrialMachine)w.getBlockEntity(a);
        var sink=(IndustrialMachine)w.getBlockEntity(b);
        var wire=state("tin_cable");
        w.setBlockAndUpdate(a.east(),wire);
        w.setBlockAndUpdate(b.west(),wire);
        h.runAfterDelay(48,()->{
            h.assertTrue(sink.energy()>12000&&source.sent()==320,"two chunks connected");
            long count=source.networkRebuilds();
            pulse(h,wire,32);
            h.runAfterDelay(35,()->{
                h.assertTrue(count>0&&source.networkRebuilds()==count,"distant changes invalidated an unrelated cache "+count+" -> "+source.networkRebuilds());
                w.setBlockAndUpdate(b.west(),Blocks.AIR.defaultBlockState());
                int snapshot=sink.energy();
                h.runAfterDelay(4,()->{
                    h.assertTrue(sink.energy()==snapshot&&source.networkRebuilds()==count+1,"break in adjacent chunk must stop immediately");
                    w.setBlockAndUpdate(b.west(),wire);
                    h.runAfterDelay(4,()->{
                        h.assertTrue(sink.energy()>snapshot&&source.networkRebuilds()==count+2,"repair should reconnect");
                        for(int i=0;i<4;i++)w.setBlockAndUpdate(a.east(i),Blocks.AIR.defaultBlockState());
                        for(int x=2800;x<=2801;x++)w.setChunkForced(x,-2800,false);
                        h.succeed();
                    });
                });
            });
        });
    }
}
