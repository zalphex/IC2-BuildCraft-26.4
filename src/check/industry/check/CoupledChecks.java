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

import static net.minecraft.core.Direction.*;

final class CoupledChecks {
    static boolean disabled(GameTestHelper h){
        boolean disabled=IndustrialChecks.class.getResource("/factorychecks-fluids.tsv")!=null;
        h.assertTrue((Fuels.get("buildcraft:oil")==null)==disabled,"BC fuel enablement follows the test profile");
        return disabled;
    }
    static void nested(GameTestHelper h){
        var level=h.getLevel();var cell=Shard.create("minecraft:water",500);
        var port=put(h,3,2,3,"compressor");
        var target=Transport.items(level,port.getBlockPos(),Direction.UP);
        var source=net.neoforged.neoforge.transfer.item.ItemResource.of(cell);
        try(var tx=net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()){
            if(!IC2Profile.classic())h.assertTrue(new Processing().lookup(level,"compressor",cell)==null,"no 500 mB snow");
            h.assertTrue(target.insert(0,source,1,tx)==0,"no incomplete vessel accepted");
            h.assertTrue(target.insert(0,net.neoforged.neoforge.transfer.item.ItemResource.of(
                stack("carbon_mesh")),9,tx)==9,"continue same transaction");
        }
        h.assertTrue(port.getItem(INPUT).isEmpty()&&Shard.volume(cell)==500,"root rollback");
        h.succeed();
    }
    static void cells(GameTestHelper h){
        var can=put(h,1,1,1,"canner");
        if(IC2Profile.classic()){
            h.assertTrue(!can.canPlaceItem(INPUT,stack("fluid_cell")),"solid canner has no liquid input in Classic");
            h.succeed();return;
        }
        if(disabled(h)){
            h.assertTrue(!can.canPlaceItem(SECOND,stack("oil_berry")),"no berry oil in disabled profile");
            h.succeed();return;
        }
        var food=stack("oil_berry",5);var cell=stack("fluid_cell",2);
        h.assertTrue(can.canPlaceItem(SECOND,food)&&can.canPlaceItem(INPUT,cell),"berry and shell slots");
        can.setItem(INPUT,cell);can.setItem(SECOND,food);can.putEnergy(800);
        var bottler=put(h,6,1,2,"fluid_bottler");
        var shard=Shard.create("buildcraft:fuel_light_heat_2",487);
        h.assertTrue(bottler.canPlaceItem(INPUT,shard),"BC fragment via native capability");
        bottler.setItem(INPUT,shard);bottler.putEnergy(200);
        var heat=put(h,6,1,5,"fluid_heat_generator");
        heat.setItem(INPUT,Shard.create("buildcraft:oil",115));
        h.runAfterDelay(206,()->{
            expect(h,can,INPUT,"fluid_cell",1);expect(h,can,SECOND,"oil_berry",1);
            h.assertTrue(volume(can.getItem(OUT))==1000&&fluid(can.getItem(OUT)).equals("buildcraft:oil"),"four berries make one bucket");
            h.assertTrue(bottler.getItem(INPUT).isEmpty()&&bottler.getItem(OUT).isEmpty()
                &&bottler.tank(0).available("buildcraft:fuel_light_heat_2")==487,"fragment consumed exactly once, temperature preserved");
            h.assertTrue(heat.getItem(INPUT).isEmpty()&&heat.getItem(OUT).isEmpty()&&heat.tank(0).available("buildcraft:oil")==115,"fragment in heat generator");
            h.succeed();
        });
    }
    static void refinery(GameTestHelper h){
        if(disabled(h)){h.succeed();return;}
        for(String suffix:List.of("","_heat_1","_heat_2"))for(String kind:List.of("oil","oil_dense","oil_distilled","oil_heavy","oil_residue",
            "fuel_dense","fuel_light","fuel_mixed_light","fuel_mixed_heavy","fuel_gaseous")){
            var expected=switch(kind){
                case "oil"->new Fuels(16,8,10,32);
                case "oil_dense","oil_distilled","oil_heavy"->new Fuels(10,16,10,32);
                case "fuel_gaseous"->new Fuels(45,16,10,90);
                case "oil_residue"->new Fuels(3,8,10,6);
                default->new Fuels(128,32,10,768);
            };
            var key="buildcraft:"+kind+suffix;
            var bucket=Stacks.vessel(new ItemStack(Items.BUCKET),key);
            h.assertTrue(expected.equals(Fuels.get(key))&&!Transport.fluid(key).isEmpty()&&volume(bucket)==1000&&fluid(bucket).equals(key),"registry, bucket, heat and electrical fuel "+key);
        }
        h.succeed();
    }
    static void line(GameTestHelper h){
        if(disabled(h)){h.succeed();return;}
        h.setBlock(3,0,4,Blocks.STONE);
        for(var d:Direction.Plane.HORIZONTAL)h.setBlock(new BlockPos(3,1,4).relative(d),Blocks.STONE);
        h.setBlock(3,1,4,BuildCraft.block("oil"));
        var pump=(Bore)bc(h,3,2,4,"pump");
        var engine=EngineChecks.engine(h,2,4,"stirling");engine.setItem(0,new ItemStack(Items.COAL));
        var transfer=FlowChecks.pipe(h,4,4,"stone");
        var fuel=put(h,5,2,4,"semifluid_generator");
        put(h,6,2,4,"copper_cable");
        var furnace=put(h,7,2,4,"electric_furnace");
        var ore=FreightChecks.bin(h,7,2);
        ore.setItem(0,new ItemStack(Items.RAW_COPPER,4));
        var supply=FreightChecks.pipe(h,7,3,"wooden");
        var feed=EngineChecks.engine(h,6,3,"stirling");feed.setItem(0,new ItemStack(Items.COAL));
        var unload=FreightChecks.pipe(h,8,4,"wooden");
        var end=FreightChecks.bin(h,9,4);
        var drive=(Engine)bc(h,8,2,5,"stirling_engine",NORTH);
        drive.setItem(0,new ItemStack(Items.COAL));EngineChecks.turnOn(h,8,5);
        h.runAfterDelay(3,()->{supply.select(NORTH);unload.select(WEST);});
        h.runAfterDelay(155,()->{
            h.assertTrue(pump.complete()&&pump.tank(0).amount()==0&&transfer.total()==0&&fuel.tank(0).available("buildcraft:oil")>800,
                "pump to generator "+pump.complete()+"/"+pump.tank(0).amount()+"/"+transfer.total()+"/"+fuel.tank(0).amount());
            h.assertTrue(ore.isEmpty()&&supply.amount()==0&&furnace.energy()>0,"delivered raw copper and EU "+furnace.energy());
        });
        h.runAfterDelay(650,()->{
            h.assertTrue(end.countItem(Items.COPPER_INGOT)==4&&furnace.getItem(OUT).isEmpty()&&unload.amount()==0,
                "four vanilla ingots, barrel="+end.countItem(Items.COPPER_INGOT)+" furnace="+furnace.getItem(OUT));
        });
        h.runAfterDelay(2180,()->{
            h.assertTrue(fuel.tank(0).amount()==0&&fuel.energy()+furnace.energy()==16000-4*300,
                "exact fuel ledger "+fuel.energy()+" + "+furnace.energy());
            h.succeed();
        });
    }
}
