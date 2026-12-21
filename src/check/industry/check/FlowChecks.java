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
import net.neoforged.neoforge.transfer.transaction.Transaction;

final class FlowChecks {
    private static final String WATER="minecraft:water",OIL="buildcraft:oil";
    private static final long MJ=Station.MJ;
    static FluidDuct pipe(GameTestHelper h,int x,int z,String material){
        return (FluidDuct)bc(h,x,2,z,material+"_fluid_pipe");
    }
    static Tank tank(GameTestHelper h,int x,int z){return (Tank)bc(h,x,2,z,"tank");}
    static void updates(GameTestHelper h){
        var inlet=tank(h,2,3);var d=pipe(h,3,3,"stone");var out=tank(h,4,3);
        h.runAfterDelay(5,()->pump(h,d,out,0,0,out.displayUpdates()));
    }
    private static void pump(GameTestHelper h,FluidDuct d,Tank out,int step,long previous,long tankStart){
        if(step==260){
            long requests=d.displayUpdates()-previous,levelUpdates=out.displayUpdates()-tankStart;
            System.out.println("FLUID_SYNC interval="+Settings.updateFactor()+" stable="+requests+" tank="+levelUpdates);
            h.assertTrue(requests==0,"steady-state pipe repeatedly updating "+requests);
            h.assertTrue(levelUpdates>=2&&levelUpdates<=(240/Settings.updateFactor()+2),"tank cadence "+levelUpdates);
            h.runAfterDelay(50,()->{
                h.assertTrue(out.amount()==5200&&d.liquid().isEmpty()&&d.displayUpdates()>previous,"drain notified without fluid loss");
                long before=out.displayUpdates();
                out.tank(0).drain(5200,true);
                h.runAfterDelay(2,()->{
                    h.assertTrue(out.displayUpdates()==before+1,"bulk drain must immediately notify");h.succeed();
                });
            });
            return;
        }
        h.assertTrue(Liquids.insert(h.getLevel(),d.getBlockPos(),WEST,OIL,20,false)==20,"steady incoming rate "+step);
        long value=step==80?d.displayUpdates():previous;
        h.runAfterDelay(1,()->pump(h,d,out,step+1,value,tankStart));
    }
    static void delay(GameTestHelper h){
        var from=tank(h,2,3);var d=pipe(h,3,3,"stone");var to=tank(h,4,3);
        h.runAfterDelay(3,()->{
            var w=h.getLevel();var p=d.getBlockPos();
            h.assertTrue(d.rate==20&&d.delay==10&&d.capacity==1000,"configured rate");
            h.assertTrue(Liquids.insert(w,p,WEST,WATER,321,true)==20&&d.total()==0&&d.liquid().isEmpty(),"rollback new liquid");
            h.assertTrue(Liquids.insert(w,p,WEST,OIL,1000,false)==20&&Liquids.insert(w,p,WEST,OIL,1,false)==0&&d.amount(WEST.ordinal())==20,"intake cap");
            h.assertTrue(Liquids.insert(w,p,EAST,WATER,10,false)==0,"pipe mixed liquids");
            h.runAfterDelay(6,()->{
                var reg=w.registryAccess();
                d.loadCustomOnly(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,reg,d.saveCustomOnly(reg)));
                h.assertTrue(d.amount(WEST.ordinal())==20&&d.liquid().equals(OIL)&&d.direction(WEST.ordinal())==-1,"restored input");
            });
            h.runAfterDelay(13,()->h.assertTrue(d.amount(6)==20&&to.amount()==0,"middle "+d.amount(6)));
            h.runAfterDelay(24,()->h.assertTrue(d.amount(EAST.ordinal())==20&&d.direction(EAST.ordinal())==1&&to.amount()==0,"exit"));
            h.runAfterDelay(34,()->{
                h.assertTrue(d.total()==0&&to.tank(0).available(OIL)==20&&d.liquid().isEmpty()&&from.amount()==0,"travel time "+d.total()+"/"+to.amount());h.succeed();
            });
        });
    }
    static void extract(GameTestHelper h){
        var from=tank(h,1,3);from.tank(0).fill(OIL,3500,true);
        var wood=pipe(h,2,3,"wooden");var gold=pipe(h,3,3,"gold");var to=tank(h,4,3);
        h.runAfterDelay(4,()->{
            h.assertTrue(wood.demand()==2*MJ&&wood.total()==0&&from.amount()==3500,"simulate 2 sections");
            h.assertTrue(wood.accept(1234000,false)==1234000&&wood.amount(WEST.ordinal())==1000&&wood.amount(6)==234&&from.amount()==2266,"extraction");
            var list=new ArrayList<ItemStack>();restore(h,wood).addDrops(list);
            h.assertTrue(list.size()==3&&list.stream().mapToInt(Shard::volume).sum()==1234,"combined drops "+list);
            h.runAfterDelay(45,()->h.assertTrue(gold.total()+wood.total()+to.amount()==1234&&to.amount()>0&&to.amount()<500,"rate and conservation "+to.amount()));
            h.runAfterDelay(190,()->{
                h.assertTrue(gold.total()+wood.total()==0&&to.tank(0).available(OIL)==1234&&from.amount()==2266,"recovered "+to.amount()+" left "+wood.total()+"/"+gold.total());h.succeed();
            });
        });
    }
    static void sort(GameTestHelper h){
        tank(h,2,3);var d=pipe(h,3,3,"diamond");var east=tank(h,4,3);var other=tank(h,3,4);
        d.template(EAST.ordinal()*9,bs("oil_bucket"));
        h.runAfterDelay(4,()->{
            var p=d.getBlockPos();var w=h.getLevel();
            h.assertTrue(Liquids.insert(w,p,WEST,OIL,73,false)==73,"fill");
            h.runAfterDelay(55,()->{
                h.assertTrue(east.tank(0).available(OIL)==73&&other.amount()==0,"preferred side "+east.amount()+" "+other.amount());
                h.assertTrue(Liquids.insert(w,p,WEST,WATER,65,false)==65,"refill");
                h.runAfterDelay(55,()->{
                    h.assertTrue(other.tank(0).available(WATER)==65&&east.amount()==73,"fallback invalid");h.succeed();
                });
            });
        });
    }
    static void woodDiamond(GameTestHelper h){
        var from=tank(h,2,3);from.tank(0).fill(WATER,4000,true);
        var pipe=pipe(h,3,3,"diamond_wooden");var to=tank(h,4,3);
        pipe.template(3,bs("oil_bucket"));
        h.runAfterDelay(3,()->{
            pipe.select(WEST);
            h.assertTrue(pipe.demand()==0,"whitelist");
            pipe.action(1,null);h.assertTrue(pipe.accept(1001001,false)==1001000,"blacklist");
            pipe.template(0,filled(WATER,1000));h.assertTrue(pipe.demand()==0,"cell filter");
            h.runAfterDelay(67,()->{
                h.assertTrue(from.amount()==2999&&to.amount()==1001&&pipe.total()==0,"volume "+from.amount()+"/"+to.amount());h.succeed();
            });
        });
    }
    static void voidPipe(GameTestHelper h){
        var from=tank(h,2,3);var d=pipe(h,3,3,"void");var to=tank(h,4,3);
        h.runAfterDelay(3,()->{
            var input=d.fluidHandler(WEST);var other=d.fluidHandler(EAST);var oil=Transport.fluid(OIL);
            try(var tx=Transaction.open(null)){
                h.assertTrue(input.insert(0,oil,76,tx)==76,"use arm 1");
                try(var nested=Transaction.open(tx)){
                    h.assertTrue(other.insert(0,oil,78,nested)==78&&d.total()==154,"arm 2");
                }
                h.assertTrue(d.total()==76&&d.amount(EAST.ordinal())==0,"abort arm 2");tx.commit();
            }
            h.assertTrue(d.total()==76,"outer");
            h.runAfterDelay(13,()->{
                h.assertTrue(d.total()+from.amount()+to.amount()==0&&d.liquid().isEmpty(),"void retained");h.succeed();
            });
        });
    }
    static void iron(GameTestHelper h){
        var from=tank(h,2,3);var d=pipe(h,3,3,"iron");var to=tank(h,4,3);var other=tank(h,3,4);
        h.runAfterDelay(3,()->{
            d.select(EAST);
            var p=d.getBlockPos();var w=h.getLevel();
            h.assertTrue(Liquids.insert(w,p,EAST,WATER,10,false)==0&&Liquids.insert(w,p,WEST,WATER,39,false)==39,"iron one way");
            h.runAfterDelay(70,()->{
                h.assertTrue(to.amount()==39&&other.amount()==0&&from.amount()==0,"iron output "+to.amount());h.succeed();
            });
        });
    }
}
