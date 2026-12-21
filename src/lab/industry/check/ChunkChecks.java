package industry.check;

import industry.ic2.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;

public final class ChunkChecks {
    public static void run(GameTestHelper h) {
        var world=h.getLevel();
        var a=new BlockPos(16007,108,-15992);
        var b=a.east();
        var c=a.east(16);
        world.setChunkForced(1000,-1000,true);
        world.setChunkForced(1001,-1000,true);
        // GameTest ticks can run much faster than the asynchronous generation workers.
        world.getChunk(a);world.getChunk(c);
        prepare(h,a,b,c);
    }
    private static void prepare(GameTestHelper h,BlockPos a,BlockPos b,BlockPos c) {
        var world=h.getLevel();
        if(!world.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(a))||!world.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(c))){
            h.runAfterDelay(1,()->prepare(h,a,b,c));
            return;
        }
        var idle=a.south(48);
        var block=BuiltInRegistries.BLOCK.getOptional(Identifier.parse("ic2:generator")).orElseThrow().defaultBlockState();
        world.setBlockAndUpdate(a,block);
        world.setBlockAndUpdate(b,block);
        world.setBlockAndUpdate(c,block);
        var gen=(Machine)world.getBlockEntity(a);
        var other=(Machine)world.getBlockEntity(b);
        var near=(Machine)world.getBlockEntity(c);
        gen.setItem(0,new ItemStack(Items.COAL));
        other.setItem(0,new ItemStack(Items.COAL));
        near.setItem(0,new ItemStack(Items.COAL));
        ActiveChunks.working(world,idle);
        h.runAfterDelay(36,()->{
            h.assertTrue(ActiveChunks.heldByCenter(world,a)==9 && ActiveChunks.heldByCenter(world,c)==9,
                "Two overlapping squares of nine chunks expected: "+ActiveChunks.heldByCenter(world,a)+","+ActiveChunks.heldByCenter(world,c)+" idle="+ActiveChunks.heldByCenter(world,idle)+" EU "+gen.energy()+","+near.energy()+" t="+world.getGameTime());
            world.setChunkForced(1000,-1000,false);
            world.setBlockAndUpdate(b,Blocks.AIR.defaultBlockState());
        });
        h.runAfterDelay(45,()->{
            h.assertTrue(ActiveChunks.heldByCenter(world,a)==9,"Two owners in the same chunk are independent");
            world.setBlockAndUpdate(c,Blocks.AIR.defaultBlockState());
        });
        h.runAfterDelay(55,()->{
            h.assertTrue(ActiveChunks.heldByCenter(world,c)==0,"Broken machine must release its square");
            h.assertTrue(ActiveChunks.heldByCenter(world,idle)==0,"Inactive machine must release its square");
            h.assertTrue(world.getForceLoadedChunks().contains(ChunkPos.pack(c)), "Vanilla ticket was lost");
            world.setChunkForced(1001,-1000,false);
            int saved=gen.energy();
            h.runAfterDelay(30,()->{
                h.assertTrue(gen.energy()>saved,"No player in range and no vanilla ticket, but generator must continue");
                for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)
                    h.assertTrue(world.hasChunk(1000+dx,-1000+dz),"Missing loaded neighbor "+dx+" "+dz);
                world.setBlockAndUpdate(a,Blocks.AIR.defaultBlockState());
                h.runAfterDelay(4,()->{
                    h.assertTrue(ActiveChunks.heldByCenter(world,a)==0,"Last machine broken must release immediately");
                    h.succeed();
                });
            });
        });
    }
}
