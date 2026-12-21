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

import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.energy.*;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import static net.minecraft.core.Direction.*;
import static industry.buildcraft.Station.MJ;

final class ConversionChecks {
    private static EnergyHandler input(GameTestHelper h,Station s){
        return h.getLevel().getCapability(Capabilities.Energy.BLOCK,s.getBlockPos(),UP);
    }
    private static SimpleEnergyHandler receiver(GameTestHelper h,int x,int z){
        var box=new SimpleEnergyHandler(10000,10000,0);
        var p=new BlockPos(x,2,z);
        PowerPipeChecks.containers.put(h.absolutePos(p),box);h.setBlock(p,Blocks.GOLD_BLOCK);
        return box;
    }
    static void field(GameTestHelper h){
        var box=FreightChecks.bin(h,2,4);
        var obsidian=(Obsidian)FreightChecks.pipe(h,3,4,"obsidian");
        var stripes=(Stripes)FreightChecks.pipe(h,3,2,"stripes");
        var limit=PowerPipeChecks.power(h,4,7,"iron");
        limit.limit(3);
        h.runAfterDelay(3,()->{
            h.assertTrue(Settings.energy(2.5).equals("50 RF")&&Settings.energy(0.049999).equals("0 RF")
                &&limit.displayLimit()==80&&limit.unit().equals("RF"),"RF readout "+limit.status().getString());
            var w=h.getLevel();var p=net.minecraft.world.phys.Vec3.atCenterOf(obsidian.getBlockPos().east(3));
            var item=new net.minecraft.world.entity.item.ItemEntity(w,p.x,p.y,p.z,new ItemStack(Items.STONE,16),0,0,0);
            item.setNoGravity(true);w.addFreshEntity(item);
            var grab=input(h,obsidian);var striped=input(h,stripes);
            try(var tx=Transaction.openRoot()){
                h.assertTrue(grab.insert(100,tx)==100&&striped.insert(200,tx)==200,"preview field");
            }
            h.assertTrue(obsidian.amount()==0&&item.getItem().getCount()==16&&stripes.micro()==0,"no collection on abort");
            try(var tx=Transaction.openRoot()){
                h.assertTrue(grab.insert(100,tx)==100&&striped.insert(200,tx)==200,"field");
                try(var nested=Transaction.open(tx)){h.assertTrue(grab.insert(75,nested)==75,"nested field");}
                tx.commit();
            }
            h.assertTrue(obsidian.amount()==4&&item.getItem().getCount()==12&&stripes.micro()==10*MJ,"committed vacuum pull");
            h.runAfterDelay(46,()->{
                h.assertTrue(box.countItem(Items.STONE)==4&&item.getItem().getCount()==12,"one delivery");
                item.discard();h.succeed();
            });
        });
    }
    static void storage(GameTestHelper h){
        h.assertTrue(Settings.bridge()&&Settings.displayRF()&&Settings.microPerRF()==50000,"RF settings and quantisation");
        var m=(Distiller)bc(h,3,2,4,"distiller");
        var a=input(h,m);
        var b=h.getLevel().getCapability(Capabilities.Energy.BLOCK,m.getBlockPos(),EAST);
        h.assertTrue(a!=null&&b!=null&&a.getCapacityAsLong()==20480,"storage exposes 1024 MJ in RF");
        h.assertTrue(Joules.at(h.getLevel(),m.getBlockPos(),WEST)==m,"native MJ before bridge");
        try(var tx=Transaction.openRoot()){
            h.assertTrue(a.insert(1,tx)==1,"one unit");
            try(var nested=Transaction.open(tx)){
                h.assertTrue(b.insert(20700,nested)==20479,"capped at full");nested.commit();
            }
            h.assertTrue(a.getAmountAsLong()==20480&&m.demand()==0,"full in both units");
        }
        h.assertTrue(m.micro()==0,"root rollback across two faces");
        m.accept(1023*MJ+1,false);
        try(var tx=Transaction.openRoot()){
            h.assertTrue(a.insert(30,tx)==19&&b.insert(1,tx)==0&&a.extract(1,tx)==0,"sub-RF remainder");
            tx.commit();
        }
        h.assertTrue(m.demand()==49999,"exact rounding");
        h.setBlock(3,2,4,Blocks.AIR);
        try(var tx=Transaction.openRoot()){h.assertTrue(a.insert(2,tx)==0,"removed adapter");}
        h.succeed();
    }
    static void outbound(GameTestHelper h){
        var box=receiver(h,5,4);
        var j=Joules.at(h.getLevel(),h.absolutePos(new BlockPos(5,2,4)),WEST);
        h.assertTrue(j.demand()==500*MJ&&j.accept(49999,false)==0&&j.accept(500001,true)==500000&&box.getAmountAsLong()==0,"simulated external sink");
        h.assertTrue(j.accept(500001,false)==500000&&box.getAmountAsLong()==10,"fractional external delivery");
        var engine=EngineChecks.engine(h,4,4,"stirling");engine.setItem(0,new ItemStack(Items.COAL));
        var entry=PowerPipeChecks.power(h,2,6,"wooden");var pipe=PowerPipeChecks.power(h,3,6,"iron");
        var remote=receiver(h,4,6);
        h.runAfterDelay(5,()->{
            h.assertTrue(pipe.connected(EAST)&&entry.requested(WEST)>0,"RF endpoint on MJ network");
            h.assertTrue(entry.receiver(WEST).accept(2*MJ+25,false)==2*MJ+25,"unrounded injection");
        });
        h.runAfterDelay(31,()->{
            h.assertTrue(box.getAmountAsInt()>100&&(box.getAmountAsInt()-10)*50000L+engine.micro()==(1600-engine.fuelRemaining())*MJ,"Stirling into RF "+box.getAmountAsInt());
            h.assertTrue(remote.getAmountAsInt()==40&&entry.stored()+pipe.stored()==25,"kept sub-RF tail "+pipe.stored());
            PowerPipeChecks.containers.remove(h.absolutePos(new BlockPos(5,2,4)));
            PowerPipeChecks.containers.remove(h.absolutePos(new BlockPos(4,2,6)));
            h.succeed();
        });
    }
    static void exchange(GameTestHelper h){
        h.assertTrue(Settings.enabled("rf_engine")&&Settings.enabled("mj_dynamo"),"optional machines");
        var box=receiver(h,5,4);
        var dynamo=(Engine)bc(h,4,2,4,"mj_dynamo",EAST);EngineChecks.turnOn(h,4,4);
        var engine=EngineChecks.engine(h,3,4,"rf");
        engine.setItem(0,bs("gold_gear"));dynamo.setItem(0,bs("iron_gear"));
        h.assertTrue(engine.conversionRate()==7*MJ&&dynamo.conversionRate()==6*MJ,"gears");
        try(var tx=Transaction.openRoot()){
            h.assertTrue(input(h,engine).insert(1600,tx)==1600,"fuel from RF");tx.commit();
        }
        h.runAfterDelay(6,()->{
            long total=50000L*(engine.rfAmount()+dynamo.rfAmount()+box.getAmountAsInt())+engine.micro()+dynamo.micro();
            h.assertTrue(total==80*MJ&&engine.rfAmount()>0&&engine.rfAmount()<1600&&box.getAmountAsInt()>0,"RF to MJ to RF "+total);
        });
        h.runAfterDelay(30,()->{
            PowerPipeChecks.containers.remove(h.absolutePos(new BlockPos(5,2,4)));
            h.assertTrue(box.getAmountAsInt()==1600&&dynamo.micro()+engine.micro()==0,"round trip "+box.getAmountAsInt());
            h.succeed();
        });
    }
    static void items(GameTestHelper h){
        var from=FreightChecks.bin(h,1,3);
        from.setItem(0,new ItemStack(Items.DIAMOND,29));
        var wood=FreightChecks.pipe(h,2,3,"wooden");var to=FreightChecks.bin(h,3,3);
        h.runAfterDelay(4,()->{
            var input=input(h,wood);
            try(var tx=Transaction.openRoot()){
                h.assertTrue(input.insert(19,tx)==0&&input.insert(115,tx)==100,"five items");
                try(var nested=Transaction.open(tx)){
                    h.assertTrue(input.insert(120,nested)==120,"six more");nested.commit();
                }
            }
            h.assertTrue(from.countItem(Items.DIAMOND)==29&&wood.amount()==0,"rolled back, no travelling items");
            try(var tx=Transaction.openRoot()){
                h.assertTrue(input.insert(40,tx)==40,"two");
                try(var nested=Transaction.open(tx)){h.assertTrue(input.insert(80,nested)==80,"abort four");}
                tx.commit();
            }
            h.assertTrue(wood.amount()==2&&from.countItem(Items.DIAMOND)==27,"paid for two");
        });
        h.runAfterDelay(90,()->{
            h.assertTrue(to.countItem(Items.DIAMOND)==2&&from.countItem(Items.DIAMOND)==27,"delivered and no duplicates");h.succeed();
        });
    }
    static void fluid(GameTestHelper h){
        var from=FlowChecks.tank(h,1,3);from.tank(0).fill("buildcraft:oil",1234,true);
        var wood=FlowChecks.pipe(h,2,3,"wooden");var to=FlowChecks.tank(h,3,3);
        h.runAfterDelay(4,()->{
            var input=input(h,wood);
            try(var tx=Transaction.openRoot()){
                h.assertTrue(input.insert(40,tx)==24,"24 RF for 1200 mB");
                h.assertTrue(wood.total()==1200&&from.amount()==34,"held 34");
            }
            h.assertTrue(wood.total()==0&&from.amount()==1234,"rollback of both pipe sections");
            try(var tx=Transaction.openRoot()){
                h.assertTrue(input.insert(40,tx)==24&&input.insert(1,tx)==0,"34 mB worth less than one RF");tx.commit();
            }
            h.assertTrue(wood.total()==1200&&from.amount()==34,"left 34");
        });
        h.runAfterDelay(170,()->{h.assertTrue(to.amount()==1200&&wood.total()==0&&from.amount()==34,"oil delivered");h.succeed();});
    }
}
