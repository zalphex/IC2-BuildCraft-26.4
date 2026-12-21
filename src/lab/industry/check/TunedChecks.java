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

import net.minecraft.world.level.GameType;

/** Deliberately non-default settings run in their own JVM and server directory. */
final class TunedChecks {
    static void rules(GameTestHelper h){
        var world=h.getLevel();
        h.assertTrue(new Processing().lookup(world,"metal_former_cutting",stack("iron_casing"))==null,"disabled coins");
        h.assertTrue(CropCard.byName("weed").enabled()&&!CropCard.byName("redwheat").enabled()&&CropCard.all().size()==50,"preserve wild weed");
        h.assertTrue(CropCard.Seed.from(new ItemStack(Items.WHEAT_SEEDS))==null,"disabled wheat base seed");
        var crop=CropChecks.place(h,2,2,2);
        h.assertTrue(!crop.plant(new CropCard.Seed(CropCard.byName("wheat"),1,5,2,3,0),false),"no disabled crops from bags");
        h.assertTrue(Mining.value(Blocks.GRANITE.defaultBlockState())==1,"scanner custom ore");
        h.assertTrue(Craft.match(world,3,1,List.of(stack("jetpack_electric"),stack("jetpack_attachment_plate"),
                new ItemStack(Items.IRON_CHESTPLATE)))==null,"jetpack attachment blacklist");
        var p=new BlockPos(6,1,6);
        h.setBlock(p,Blocks.ENDER_CHEST);
        h.runAfterDelay(3,()->{
            h.assertTrue(world.getBlockState(h.absolutePos(p)).isAir(),"legacy disableEnderChest option");
            var ids=world.recipeAccess().recipeMap().values().stream().map(r->r.id().identifier().toString()).toList();
            h.assertTrue(!ids.contains("ic2:craft/forge_hammer")&&!ids.contains("ic2:craft/forge_hammer_2"),"disable IC2 hammer");
            h.assertTrue(ids.contains("minecraft:chest")&&!ids.contains("minecraft:ender_chest")&&!ids.contains("minecraft:paper"),"purge two vanilla recipe outputs");
            h.succeed();
        });
    }
    static void loss(GameTestHelper h){
        var from=put(h,1,1,3,"batbox",Direction.EAST);
        for(int x=2;x<6;x++)put(h,x,1,3,"copper_cable");
        var to=put(h,6,1,3,"batbox",Direction.EAST);
        from.putEnergy(320);
        h.runAfterDelay(12,()->{
            h.assertTrue(to.energy()==311&&to.fractionalEU()==990&&from.energy()==0,
                "10 unrounded (4 x 0.2 + 0.001) losses: "+to.energy()+" + "+to.fractionalEU());
            var clone=copy(h,to);
            h.assertTrue(clone.fractionalEU()==990,"fractional EU survives save and load");
            h.succeed();
        });
    }
    static void balance(GameTestHelper h){
        var miner=put(h,1,1,1,"miner");
        var advanced=put(h,3,1,1,"advanced_miner");
        var solid=put(h,5,1,1,"mass_fabricator");
        var liquid=put(h,7,1,1,"matter_generator");
        var iron=put(h,1,1,4,"iron_furnace");
        var mill=put(h,3,1,4,"water_generator");
        h.assertTrue(miner.tier()==4&&advanced.tier()==5,"miner tier and upper bound");
        h.assertTrue(solid.tier()==2&&liquid.tier()==1&&liquid.energyCapacity()==500,"independent UU tiers and cost "+liquid.energyCapacity());
        h.assertTrue(iron.burnValue(stack("scrap"))==0&&!iron.canPlaceItem(FUEL,stack("scrap_box")),"scrap disabled in IC2 only");
        h.assertTrue(mill.canPlaceItemThroughFace(INPUT,new ItemStack(Items.WATER_BUCKET),Direction.UP),"water automation enabled");
        h.assertTrue(Fuels.get("ic2:biomass")==null&&Fuels.get("ic2:biogas").heatPerTick()==64&&
            Fuels.get("ic2:biogas").euPerMb()==32&&Fuels.get("buildcraft:oil")==null,"fuel toggles");
        var can=put(h,8,1,8,"canner");
        h.assertTrue(!can.canPlaceItem(SECOND,stack("oil_berry"))&&!can.canPlaceItem(INPUT,stack("fluid_cell")),"BuildCraft berry recipe disabled too");
        solid.putEnergy(500);solid.setItem(INPUT,stack("scrap"));
        liquid.putEnergy(499);
        h.runAfterDelay(12,()->{
            expect(h,solid,OUT,"matter",1);
            h.assertTrue(liquid.tank(0).amount()==0,"liquid threshold");
            liquid.putEnergy(1);
        });
        h.runAfterDelay(16,()->{
            h.assertTrue(liquid.tank(0).amount()==1&&liquid.energy()==0,"UU cost applied once");
            h.succeed();
        });
    }
    static void conversions(GameTestHelper h){
        var hand=put(h,1,1,2,"manual_kinetic_generator");
        hand.activate(h.makeMockPlayer(GameType.SURVIVAL));
        h.assertTrue(hand.heat()==800,"manual modifier");
        put(h,2,1,2,"kinetic_generator",Direction.WEST);
        var box=put(h,3,1,2,"mfsu",Direction.EAST);
        var heater=put(h,1,1,4,"electric_heat_generator",Direction.EAST);
        heater.putEnergy(15);heater.setItem(0,stack("coil"));
        TestMeter.advance(h.getLevel(),heater.getBlockPos(),1);
        h.assertTrue(heater.heat()==7&&heater.energy()==11,"fractional debit "+heater.heat()+"/"+heater.energy());
        var clone=copy(h,heater);
        h.assertTrue(clone.heat()==7&&clone.energy()==11,"partial conversion survives a save");
        var electric=put(h,2,1,6,"electric_kinetic_generator",Direction.SOUTH);
        electric.putEnergy(100);
        var rt=HeatChecks.hot(h,5,1,6,Direction.EAST);
        var solid=put(h,2,1,8,"solid_heat_generator",Direction.EAST);
        solid.setItem(INPUT,new ItemStack(Items.COAL));
        h.runAfterDelay(7,()->{
            h.assertTrue(box.energy()==399&&box.fractionalEU()==999&&hand.heat()==0,"EU per KU with terminal loss");
            h.assertTrue(electric.heat()==600&&electric.energy()==0,"electric drive");
            h.assertTrue(rt.heat()==32&&solid.heat()==10,"thermal sources");
            h.assertTrue(heater.heat()==10&&heater.energy()==10,"prepaid half EU reused");
            h.succeed();
        });
    }
    static void liquids(GameTestHelper h){
        HeatChecks.hot(h,2,1,2,Direction.EAST);
        var ferment=put(h,3,1,2,"fermenter",Direction.WEST);
        ferment.tank(0).fill("ic2:biomass",92,true);
        var hx=put(h,5,1,2,"liquid_heat_exchanger",Direction.UP);
        for(int i=0;i<5;i++)hx.setItem(HeatSource.EXCHANGER+i,stack("heat_conductor"));
        hx.tank(0).fill("minecraft:lava",100,true);
        var st=(Steam)put(h,3,1,6,"stirling_kinetic_generator",Direction.EAST);
        HeatChecks.hot(h,2,1,6,Direction.EAST);
        st.tank(0).fill("minecraft:water",10,true);
        h.runAfterDelay(45,()->{
            h.assertTrue(ferment.tank(0).amount()==2&&ferment.tank(1).amount()==360,"biomass/biogas");
            expect(h,ferment,OUT,"fertilizer",1);
            h.assertTrue(hx.tank(0).amount()==95&&hx.tank(1).amount()==5&&hx.heat()==50,"10 HU per mB");
            h.assertTrue(st.kinetic()==360&&st.tank(0).amount()==0&&st.tank(1).amount()==10,"3 HU water steps "+st.kinetic());
            h.succeed();
        });
    }
    static void steam(GameTestHelper h){
        h.assertTrue(Steam.externalSteam().equals("factorychecks:steam"),"third-party steam discovered");
        for(int k=0;k<2;k++){
            int z=3+3*k;
            var press=put(h,4,1,z,"steam_repressurizer",Direction.EAST);
            HeatChecks.hot(h,3,1,z,Direction.EAST);
            press.tank(0).fill(k==0?"ic2:steam":"ic2:superheated_steam",127,true);
            int expected=12*(k==0?21:39);
            h.runAfterDelay(5+k,()->{
                h.assertTrue(press.tank(0).amount()==7&&press.tank(1).available("factorychecks:steam")==expected,"only full 10 mB batches");
            });
        }
        h.runAfterDelay(9,h::succeed);
    }
}
