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

final class FluidPipeChecks {
    static LiquidPipe pipe(GameTestHelper h,int x,int z,String id){
        var pos=new BlockPos(x,1,z);h.setBlock(pos,BuiltInRegistries.BLOCK.getValue(Identifier.parse("ic2:"+id)));
        return h.getBlockEntity(pos,LiquidPipe.class);
    }
    static void network(GameTestHelper h){
        var source=put(h,1,1,1,"steel_tank");
        source.changeFluid(false,5000);
        var a=pipe(h,2,1,"bronze_pipe_small");
        var b=pipe(h,3,1,"steel_pipe_large");
        var sink=put(h,4,1,1,"iron_tank");
        a.connect(Direction.WEST,true);
        a.connect(Direction.EAST,true);
        b.connect(Direction.EAST,true);
        h.assertTrue(a.capacity()==800&&a.rate()==40&&b.capacity()==9600&&b.rate()==480,"bronze and steel sizes");
        h.assertTrue(b.connected(Direction.WEST),"wrench connects both ends");
        a.setItem(Direction.WEST.ordinal(),stack("pump_lv"));
        h.runAfterDelay(30,()->{
            h.assertTrue(sink.water()>700&&source.water()+a.water()+b.water()+sink.water()==5000,"pipe network mass balance "+sink.water());
            a.connect(Direction.EAST,false);
            h.assertTrue(!b.connected(Direction.WEST)&&Transport.fluids(h.getLevel(),b.getBlockPos(),Direction.WEST)==null,"closed pipe cannot transfer");
            h.runAfterDelay(6,()->{
                int total=sink.water();
                h.runAfterDelay(28,()->{
                    h.assertTrue(sink.water()==total&&a.water()==800,"detached pipe fills and stops");
                    a.connect(Direction.EAST,true);
                    h.runAfterDelay(210,()->{
                        h.assertTrue(source.water()==0&&sink.water()>=4998&&sink.water()+b.water()+a.water()==5000,"no losses after reconnection "+sink.water());
                        h.succeed();
                    });
                });
            });
        });
    }
    static void split(GameTestHelper h){
        var router=put(h,3,1,4,"fluid_distributor",Direction.NORTH);
        var a=put(h,2,1,4,"tank");
        var b=put(h,4,1,4,"tank");
        var c=put(h,3,1,3,"tank");
        h.assertTrue(Liquids.insert(h.getLevel(),router.getBlockPos(),Direction.UP,"minecraft:water",500,false)==0,"front input only");
        router.changeFluid(false,1000);
        h.runAfterDelay(4,()->{
            h.assertTrue(a.water()==500&&b.water()==500&&c.water()==0,"equal share");
            router.action(0,null);router.changeFluid(false,1000);
            h.runAfterDelay(4,()->{
                h.assertTrue(c.water()==1000&&router.mayFill(0,Direction.WEST),"concentrate out front");
                h.succeed();
            });
        });
    }
    static void weighted(GameTestHelper h){
        var r=(FluidRouter)put(h,3,1,4,"weighted_fluid_distributor",Direction.NORTH);
        var a=put(h,2,1,4,"tank");a.changeFluid(false,23800);
        var b=put(h,4,1,4,"tank");
        r.action(Direction.WEST.ordinal(),null);r.action(10+Direction.EAST.ordinal(),null);
        h.assertTrue(((FluidRouter)copy(h,r)).priority().equals(List.of(Direction.WEST,Direction.EAST)),"priority reload");
        r.changeFluid(false,1000);
        h.runAfterDelay(4,()->{
            h.assertTrue(a.water()==24000&&b.water()==800,"ordered overflow");
            h.succeed();
        });
    }
    static void regulator(GameTestHelper h){
        var m=put(h,2,1,2,"fluid_regulator",Direction.EAST);
        m.putEnergy(60);m.changeFluid(false,1000);m.action(250,null);m.action(1001,null);
        var tank=put(h,3,1,2,"tank");tank.changeFluid(false,23600);
        h.runAfterDelay(5,()->{
            h.assertTrue(m.water()==600&&tank.water()==24000&&m.energy()==40,"charge 10 EU per accepted batch, preserve partial fills");
            h.succeed();
        });
    }
    static void selectedChunks(GameTestHelper h){
        var loader=(ChunkLoader)put(h,1,1,3,"chunk_loader");
        loader.action(0x88,null);
        loader.action(0x8e,null);
        loader.action(0x89,null);
        loader.putEnergy(40);
        h.assertTrue(loader.selected(0,0)&&loader.selected(1,0)&&loader.count()==2,"selection constraints");
        h.runAfterDelay(6,()->{
            h.assertTrue(loader.held()==2&&loader.energy()>=24&&loader.energy()<=32,"two chunks, 2EU/t "+loader.held()+" "+loader.energy());
            var clone=(ChunkLoader)copy(h,loader);
            h.assertTrue(clone.selected(1,0)&&clone.count()==2,"selected tickets survive load");
        });
        h.runAfterDelay(24,()->{
            h.assertTrue(loader.held()==0&&loader.energy()==0&&!loader.running(),"out of EU releases manual tickets");
            for(int i=4;i<=12;i++)for(int j=4;j<=12;j++)loader.action(i|(j<<4),null);
            h.assertTrue(loader.count()==25,"default Forge depth");
            h.succeed();
        });
    }
}
