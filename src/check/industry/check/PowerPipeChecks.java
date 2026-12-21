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
import static net.minecraft.core.Direction.*;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.transfer.energy.*;
import net.neoforged.neoforge.transfer.transaction.Transaction;

final class PowerPipeChecks {
    static final Map<BlockPos,SimpleEnergyHandler> containers=new HashMap<>();
    static void capabilities(RegisterCapabilitiesEvent e){
        e.registerBlock(Capabilities.Energy.BLOCK,(world,p,s,be,d)->containers.get(p),Blocks.GOLD_BLOCK);
    }
    static PowerDuct power(GameTestHelper h,int x,int z,String material){
        return (PowerDuct)bc(h,x,2,z,material+"_power_pipe");
    }
    static void fuel(GameTestHelper h){
        var e=EngineChecks.engine(h,1,3,"stirling");e.setItem(0,new ItemStack(Items.COAL));
        var entry=power(h,2,3,"wooden");var a=power(h,3,3,"cobblestone");
        var b=power(h,4,3,"gold");var dest=(Distiller)bc(h,5,2,3,"distiller");
        h.runAfterDelay(35,()->{
            h.assertTrue(entry.connected(WEST)&&a.receiver(WEST)==null&&entry.receiver(WEST)!=null&&entry.rf(WEST)==null,"MJ connection");
            h.assertTrue(entry.receiver(WEST).demand()==4*MJ,"query saturation "+entry.requested(WEST));
            long energy=e.micro()+entry.stored()+a.stored()+b.stored()+dest.micro();
            h.assertTrue(dest.micro()>=24*MJ&&energy==(1600-e.fuelRemaining())*MJ,"conservation in flight "+energy+" stored "+dest.micro()+" burnt "+(1600-e.fuelRemaining()));
            h.assertTrue(entry.intensity(EAST)>0&&a.direction(WEST)==1&&b.direction(EAST)==-1,"flow display");h.succeed();
        });
    }
    static void split(GameTestHelper h){
        var wood=power(h,3,4,"diamond_wooden");var d=power(h,4,4,"diamond");
        var a=(Distiller)bc(h,5,2,4,"distiller");var b=(Distiller)bc(h,4,2,5,"distiller");
        a.accept(1021*MJ,false);b.accept(1015*MJ,false);
        h.runAfterDelay(6,()->{
            Joules port=wood.receiver(WEST);
            h.assertTrue(port.demand()==12*MJ&&port.accept(4*MJ,true)==4*MJ&&wood.stored()==0,"3:9 requests "+port.demand());
            port.accept(4*MJ,false);
            var copy=(PowerDuct)restore(h,wood);
            h.assertTrue(copy.stored()==4*MJ,"in flight persistence");
            h.runAfterDelay(5,()->{
                h.assertTrue(a.demand()==2*MJ&&b.demand()==6*MJ&&d.stored()==0,"weighted "+a.demand()+"/"+b.demand());
                port.accept(10*MJ,false);
                h.runAfterDelay(8,()->{
                    h.assertTrue(a.demand()+b.demand()==0&&port.demand()==0&&wood.stored()+d.stored()==2*MJ,"clog conservation "+wood.stored()+"/"+d.stored());h.succeed();
                });
            });
        });
    }
    static void limit(GameTestHelper h){
        var entry=power(h,2,3,"wooden");var limiter=power(h,3,3,"iron");var dest=(Distiller)bc(h,4,2,3,"distiller");
        limiter.limit(4);
        h.runAfterDelay(6,()->{
            h.assertTrue(entry.requested(WEST)==2*MJ&&limiter.displayLimit()==2,"2 MJ shift");
            limiter.limit(6);
            h.runAfterDelay(6,()->{
                h.assertTrue(entry.requested(WEST)==0&&limiter.maximum()==0,"disabled pipe");
                limiter.limit(5);
                h.runAfterDelay(5,()->{
                    h.assertTrue(entry.requested(WEST)==MJ,"reopen demand");
                    entry.receiver(WEST).accept(MJ,false);
                    h.runAfterDelay(4,()->{h.assertTrue(dest.micro()==MJ,"transmission");h.succeed();});
                });
            });
        });
    }
    static void flux(GameTestHelper h){
        var w=h.getLevel();var box=new SimpleEnergyHandler(1000,1000,0);
        var p=new BlockPos(6,2,4);var abs=h.absolutePos(p);containers.put(abs,box);
        h.setBlock(p,Blocks.GOLD_BLOCK);
        var wood=(PowerDuct)bc(h,3,2,4,"wooden_rf_pipe");var line=(PowerDuct)bc(h,4,2,4,"stone_rf_pipe");
        var end=(PowerDuct)bc(h,5,2,4,"diamond_rf_pipe");var other=power(h,3,3,"stone");
        if(!Settings.rfPipes()){
            h.assertTrue(Settings.oldMjTextures(),"legacy MJ texture replacement enabled");
            var reg=w.registryAccess();var saved=wood.saveCustomOnly(reg);
            saved.putLong("Held1",2620);saved.putLong("Supply3",316);
            wood.loadCustomOnly(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,reg,saved));
            h.runAfterDelay(15,()->{
                containers.remove(abs);
                h.assertTrue(!Settings.enabled("wooden_rf_pipe")&&Settings.enabled("wooden_power_pipe")&&other.maximum()>0,"MJ still available");
                h.assertTrue(w.getCapability(Capabilities.Energy.BLOCK,wood.getBlockPos(),WEST)==null
                    &&!wood.connected(EAST)&&!line.connected(WEST)&&!end.connected(EAST)&&box.getAmountAsInt()==0,"disabled RF pipe stays disconnected");
                h.assertTrue(wood.stored()==2936&&((PowerDuct)restore(h,wood)).stored()==2936,"existing RF buffers survive disabling");
                h.succeed();
            });
            return;
        }
        h.runAfterDelay(5,()->{
            var input=w.getCapability(Capabilities.Energy.BLOCK,wood.getBlockPos(),WEST);
            h.assertTrue(input!=null&&line.rf(WEST)==null&&wood.receiver(WEST)==null&&!wood.connected(NORTH)&&!other.connected(SOUTH),"networks separate");
            h.assertTrue(wood.requested(WEST)==80,"RF request "+wood.requested(WEST));
            try(var tx=Transaction.open(null)){h.assertTrue(input.insert(160,tx)==160,"rf simulation");}
            h.assertTrue(wood.stored()==0,"RF rollback");
            try(var tx=Transaction.open(null)){
                h.assertTrue(input.insert(111,tx)==111&&input.insert(111,tx)==49,"input limit");tx.commit();
            }
            h.runAfterDelay(9,()->{
                containers.remove(abs);
                h.assertTrue(wood.stored()+line.stored()+end.stored()==0&&box.getAmountAsInt()==160,"received RF "+box.getAmountAsInt());h.succeed();
            });
        });
    }
}
