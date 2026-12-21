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

final class SteamChecks {
    private static void supply(GameTestHelper h,int x,int z,Direction d){
        var box=put(h,x-d.getStepX(),1,z-d.getStepZ(),"mfsu",d);
        box.putEnergy(700000);
        var heater=put(h,x,1,z,"electric_heat_generator",d);
        for(int i=0;i<10;i++)heater.setItem(i,stack("coil"));
    }
    static void boiler(GameTestHelper h){
        supply(h,3,3,Direction.EAST);
        var boiler=(Steam)put(h,4,1,3,"steam_generator");
        var tank=put(h,5,1,3,"tank");
        boiler.changeFluid(false,1000);
        h.runAfterDelay(2140,()->{
            h.assertTrue(boiler.temperature()>=100&&boiler.temperature()<155&&boiler.scale()==0,"closed feed warms boiler "+boiler.temperature());
            boiler.action(1,null);
        });
        h.runAfterDelay(2250,()->{
            h.assertTrue(boiler.inputHeat()==100&&boiler.outputFluid().equals("ic2:steam"),"normal steam");
            h.assertTrue(boiler.scale()==1000-boiler.water()&&boiler.scale()>=108,"scale with water");
            h.assertTrue(tank.tank(0).available("ic2:steam")==boiler.scale()*100,"100 mB steam per mB water");
            h.succeed();
        });
    }
    static void pressure(GameTestHelper h){
        supply(h,3,4,Direction.EAST);
        supply(h,4,3,Direction.SOUTH);
        var boiler=(Steam)put(h,4,1,4,"steam_generator");
        var tank=put(h,5,1,4,"tank");
        boiler.tank(0).fill("ic2:distilled_water",1000,true);
        boiler.action(2220,null);boiler.action(1,null);
        h.runAfterDelay(3250,()->{
            h.assertTrue(boiler.temperature()<374&&boiler.outputFluid().isEmpty()&&tank.tank(0).amount()==0,
                "220 bar needs 374 degrees, now "+boiler.temperature());
        });
        h.runAfterDelay(3860,()->{
            var copy=(Steam)copy(h,boiler);
            h.assertTrue(copy.pressure()==220&&copy.temperature()>=373.9999F&&copy.scale()==0,"pressure + temperature after save "+copy.temperature());
            h.assertTrue(boiler.outputFluid().equals("ic2:superheated_steam")&&boiler.inputHeat()==200,"superheated steam");
            h.assertTrue(tank.tank(0).available("ic2:superheated_steam")>0,"hot steam in output tank");
            h.succeed();
        });
    }
    static void steam(GameTestHelper h){
        var hot=(Steam)put(h,4,1,4,"steam_kinetic_generator",Direction.WEST);
        var normal=(Steam)put(h,5,1,4,"steam_kinetic_generator",Direction.SOUTH);
        var cold=put(h,6,1,4,"condenser");
        put(h,3,1,4,"kinetic_generator",Direction.EAST);
        var eu=put(h,2,1,4,"mfsu",Direction.WEST);
        put(h,5,1,5,"kinetic_generator",Direction.NORTH);
        var eu2=put(h,5,1,6,"mfsu",Direction.SOUTH);
        hot.setItem(INPUT,stack("steam_turbine"));normal.setItem(INPUT,stack("steam_turbine"));
        hot.tank(0).fill("ic2:superheated_steam",1000,true);
        h.runAfterDelay(18,()->{
            h.assertTrue(eu.energy()==1000&&eu2.energy()==500,"two steam stages EU "+eu.energy()+" "+eu2.energy());
            h.assertTrue(cold.progress()==900&&normal.tank(1).available("ic2:distilled_water")==1,"10:90 split");
            h.assertTrue(!normal.venting()&&!hot.venting(),"all steam accepted");
            h.succeed();
        });
    }
    static void condenser(GameTestHelper h){
        var cold=put(h,3,1,3,"condenser");
        cold.tank(0).fill("ic2:steam",100000,true);cold.setItem(CAN,stack("fluid_cell"));
        for(int i=0;i<4;i++)cold.setItem(i,stack("heat_vent"));
        cold.putEnergy(1600);
        h.runAfterDelay(210,()->{
            h.assertTrue(Stacks.fluid(cold.getItem(FILLED)).equals("ic2:distilled_water")&&cold.energy()==0,"four vents, 500mB/t into 1B water");
            h.succeed();
        });
    }
    static void stirling(GameTestHelper h){
        HeatChecks.hot(h,3,1,4,Direction.EAST);
        var unit=(Steam)put(h,4,1,4,"stirling_kinetic_generator",Direction.EAST);
        put(h,5,1,4,"kinetic_generator",Direction.WEST);
        var box=put(h,6,1,4,"cesu",Direction.EAST);
        unit.changeFluid(false,1000);
        h.runAfterDelay(72,()->{
            h.assertTrue(unit.tank(1).available("ic2:hot_water")==1000&&box.energy()==3000,"4 HU to 12 KU and 1 mB hot water");
            h.succeed();
        });
    }
}
