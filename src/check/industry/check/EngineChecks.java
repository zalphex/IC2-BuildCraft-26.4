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
import static industry.buildcraft.Station.MJ;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.minecraft.world.level.ChunkPos;

final class EngineChecks {
    static void turnOn(GameTestHelper h,int x,int z){h.setBlock(x,1,z,Blocks.REDSTONE_BLOCK);}
    static Engine engine(GameTestHelper h,int x,int z,String id){
        var e=(Engine)bc(h,x,2,z,id+"_engine",Direction.EAST);turnOn(h,x,z);return e;
    }
    static void coal(GameTestHelper h){
        var dist=(Distiller)bc(h,5,2,5,"distiller");
        var e=engine(h,4,5,"stirling");e.setItem(0,new ItemStack(Items.COAL));
        var b=engine(h,3,5,"stirling");b.setItem(0,new ItemStack(Items.COAL));
        var c=engine(h,2,5,"stirling");c.setItem(0,new ItemStack(Items.COAL));
        var d=engine(h,1,5,"stirling");d.setItem(0,new ItemStack(Items.COAL));
        h.runAfterDelay(22,()->{
            h.assertTrue(e.fuelMax()==1600&&e.fuelRemaining()<1590&&e.micro()==0&&e.lastSent()==MJ,"stirling output "+e.micro()+" "+e.fuelRemaining());
            h.assertTrue(c.lastSent()==MJ&&b.lastSent()==MJ&&d.lastSent()==0&&d.micro()>0,"engine chain cutoff");
            long total=dist.micro()+e.micro()+b.micro()+c.micro()+d.micro();
            h.assertTrue(total==4L*(1600-e.fuelRemaining())*MJ,"duplicate output "+total);
            var copy=(Engine)restore(h,d);
            h.assertTrue(copy.micro()==d.micro()&&copy.fuelRemaining()==d.fuelRemaining()&&copy.temperature()==d.temperature(),"stirling persistence");
            h.succeed();
        });
    }
    static void redstone(GameTestHelper h){
        var e=engine(h,4,5,"redstone");
        var dist=(Distiller)bc(h,5,2,5,"distiller");
        h.runAfterDelay(100,()->{
            h.assertTrue(dist.micro()==0&&!e.pumping()&&e.temperature()>20,"wood power used by incompatible receiver "+e.temperature());
            h.succeed();
        });
    }
    static void oil(GameTestHelper h){
        var e=engine(h,4,5,"combustion");
        var dist=(Distiller)bc(h,5,2,5,"distiller");
        h.assertTrue(e.tank(0).fill("buildcraft:oil_heat_1",5,true)==0,"accepted hot fuel");
        h.assertTrue(e.tank(0).fill("buildcraft:oil",8,true)==8,"eight mB of crude");
        h.runAfterDelay(86,()->{
            h.assertTrue(e.tank(2).amount()==1&&e.tank(0).amount()==0&&e.micro()==0&&dist.micro()==240*MJ,
                "8 mB crude -> 240 MJ + 1 mB residue, got "+dist.micro()+" and "+e.tank(2).amount());
            h.assertTrue(Math.abs(e.temperature()-20.552)<.00001,"temperature "+e.temperature());
            var copy=(Engine)restore(h,e);
            h.assertTrue(copy.tank(2).amount()==1&&Math.abs(copy.temperature()-e.temperature())<.00001,"saved residue");
            h.setBlock(4,1,5,Blocks.AIR);
            h.runAfterDelay(2,()->{
                h.assertTrue(e.penalty()>0,"cooldown triggered");
                h.runAfterDelay(30,()->{
                    h.assertTrue(e.penalty()==0&&e.temperature()==20,"cooldown release");h.succeed();
                });
            });
        });
    }
    static void gas(GameTestHelper h){
        var e=engine(h,4,5,"combustion");
        var dist=(Distiller)bc(h,5,2,5,"distiller");
        e.tank(0).fill("buildcraft:fuel_gaseous",80,true);
        h.runAfterDelay(174,()->{
            h.assertTrue(e.tank(2).amount()==0&&e.tank(0).amount()==0&&e.micro()+dist.micro()==1200*MJ,
              "fractional gas 80 x 1.875 ticks -> 1200 MJ, got "+(e.micro()+dist.micro()));
            h.succeed();
        });
    }
    static void distill(GameTestHelper h){
        var list=new ArrayList<Distiller>();int i=0;
        for(var r:Refinery.of(h.getLevel().recipeAccess().recipeMap()).distilling.values()){
            var d=(Distiller)bc(h,i+1,2,6,"distiller");
            list.add(d);i++;
            h.assertTrue(d.accept(1024*MJ,true)==1024*MJ&&d.micro()==0,"test-only accept changed state");
            d.accept(1024*MJ,false);d.tank(0).fill(r.input(),r.amount(),true);
            h.assertTrue(!d.mayFill(0,Direction.UP)&&d.mayFill(0,Direction.WEST)&&d.mayDrain(2,Direction.DOWN)&&!d.mayDrain(1,Direction.DOWN),"distiller sides");
        }
        h.runAfterDelay(13,()->{
            int j=0;
            for(var r:Refinery.of(h.getLevel().recipeAccess().recipeMap()).distilling.values()){
                var d=list.get(j++);
                h.assertTrue(d.micro()==1024*MJ-r.cost()&&d.paid()==0,"energy "+r.input()+" "+d.micro()+" "+d.paid());
                h.assertTrue(d.tank(0).amount()==0&&d.tank(1).available(r.gas())==r.upper()&&d.tank(2).available(r.liquid())==r.lower(),"fractions "+r.input());
            }
            h.succeed();
        });
    }
    static void blocked(GameTestHelper h){
        var d=(Distiller)bc(h,5,2,6,"distiller");d.accept(900*MJ,false);
        d.tank(0).fill("buildcraft:oil",8,true);
        h.runAfterDelay(3,()->{
            h.assertTrue(d.paid()>0&&d.paid()<32*MJ,"prepaid "+d.paid());
            var copy=(Distiller)restore(h,d);
            h.assertTrue(copy.paid()==d.paid()&&copy.micro()==d.micro(),"saved work");
            d.tank(1).fill("buildcraft:fuel_gaseous",4000,true);
            h.runAfterDelay(3,()->{
                h.assertTrue(d.micro()==900*MJ&&d.tank(0).amount()==8&&d.tank(2).amount()==0&&!d.running(),"lost inputs or partial products");h.succeed();
            });
        });
    }
    static void tower(GameTestHelper h){
        var low=(Tank)bc(h,5,1,5,"tank");var middle=(Tank)bc(h,5,2,5,"tank");var top=(Tank)bc(h,5,3,5,"tank");
        var cap=top.fluidHandler(Direction.UP);
        var oil=Transport.fluid("buildcraft:oil");
        var gas=Transport.fluid("buildcraft:fuel_gaseous");
        try(var tx=Transaction.open(null)){
            h.assertTrue(cap.insert(0,oil,20000,tx)==20000&&middle.amount()==20000,"bulk fill");
            h.assertTrue(cap.insert(0,gas,1,tx)==0,"mixing fluids");
        }
        h.assertTrue(top.amount()==0,"rolled back across column");
        try(var tx=Transaction.open(null)){
            cap.insert(0,oil,18000,tx);tx.commit();
        }
        h.assertTrue(low.tank(0).amount()==16000&&middle.tank(0).amount()==2000&&top.tank(0).amount()==0,"oil should sink");
        try(var tx=Transaction.open(null)){
            h.assertTrue(cap.extract(0,oil,50000,tx)==18000,"drain");tx.commit();
        }
        try(var tx=Transaction.open(null)){
            cap.insert(0,gas,17000,tx);tx.commit();
        }
        h.assertTrue(low.tank(0).amount()==0&&middle.tank(0).amount()==1000&&top.tank(0).amount()==16000,"gas should float");
        h.getLevel().removeBlock(middle.getBlockPos(),false);
        h.assertTrue(top.capacity()==16000&&low.capacity()==16000&&cap.getAmountAsLong(0)==16000,"split column");
        h.succeed();
    }
    static void tickets(GameTestHelper h){
        var world=h.getLevel();var p=new BlockPos(-20003,170,20007);
        long started=System.nanoTime();
        world.setChunkForced(p.getX()>>4,p.getZ()>>4,true);world.getChunk(p);await(h,p,started);
    }
    private static void await(GameTestHelper h,BlockPos p,long started){
        var world=h.getLevel();
        if(!world.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(p))){
            if(h.getTick()>4900){
                world.setChunkForced(p.getX()>>4,p.getZ()>>4,false);
                h.fail("Vanilla chunk still not ticking before engine placement after "+(System.nanoTime()-started)/1000000+" ms");return;
            }
            h.runAfterDelay(1,()->await(h,p,started));return;
        }
        long begin=h.getTick();
        System.out.println("BC_CHUNK_READY at="+begin+" elapsed_ms="+(System.nanoTime()-started)/1000000);
        world.setBlockAndUpdate(p,BuildCraft.block("stirling_engine").defaultBlockState().setValue(BlockStateProperties.FACING,Direction.EAST));
        var e=(Engine)world.getBlockEntity(p);
        world.setBlockAndUpdate(p.east(),BuildCraft.block("distiller").defaultBlockState());
        var machine=(Distiller)world.getBlockEntity(p.east());
        world.setBlockAndUpdate(p.below(),Blocks.REDSTONE_BLOCK.defaultBlockState());
        e.setItem(0,new ItemStack(Items.COAL));
        h.runAfterDelay(35,()->{
            h.assertTrue(ActiveChunks.heldByCenter(world,p)==9,"engine 3 x 3");
            world.setChunkForced(p.getX()>>4,p.getZ()>>4,false);
            var stored=machine.micro();
            h.runAfterDelay(60,()->{
                h.assertTrue(machine.micro()>=stored+57*MJ&&ActiveChunks.heldByCenter(world,p)==9,"offline MJ generation");
                world.removeBlock(p,false);world.removeBlock(p.east(),false);world.removeBlock(p.below(),false);
                h.runAfterDelay(3,()->{
                    h.assertTrue(h.getTick()-begin==98&&ActiveChunks.heldByCenter(world,p)==0,"98 ticks from placement, engine removal");
                    System.out.println("BC_CHUNK_OFFLINE gained_mj="+(machine.micro()-stored)/MJ+" elapsed_ticks="+(h.getTick()-begin));
                    h.succeed();
                });
            });
        });
    }
}
