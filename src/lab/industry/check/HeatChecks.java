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

final class HeatChecks {
    static void rotors(GameTestHelper h){
        var m=(Rotor)put(h,3,2,4,"wind_kinetic_generator",Direction.EAST);
        m.setItem(INPUT,stack("rotor_wood"));
        var w=(Rotor)put(h,2,2,4,"water_kinetic_generator",Direction.WEST);
        h.assertTrue(m.diameter()==5&&m.getItem(INPUT).getMaxDamage()==10800,"blade diameter and wear");
        h.assertTrue(!w.canPlaceItem(0,stack("rotor_wood"))&&w.canPlaceItem(0,stack("rotor_steel")),"water rotor choice");
        h.assertTrue(m.checkSpace(h.getLevel(),true)==0,"clear rotor plane");
        h.setBlock(4,4,6,Blocks.STONE);
        h.assertTrue(m.checkSpace(h.getLevel(),true)>0,"obstruction at tip");
        h.setBlock(4,4,6,Blocks.AIR);
        put(h,7,3,4,"wind_kinetic_generator",Direction.EAST);
        h.assertTrue(m.checkSpace(h.getLevel(),false)<0,"neighbor wind mill interference");
        h.runAfterDelay(35,()->{
            h.assertTrue(m.speed()==0&&m.obstructed()&&m.produced()==0,"blocked rotor stopped");
            h.succeed();
        });
    }
    static void manual(GameTestHelper h){
        var m=put(h,1,1,1,"manual_kinetic_generator");
        var p=h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        m.activate(p);m.activate(p);m.activate(p);
        h.assertTrue(m.heat()==1000,"manual capacity");
        put(h,2,1,1,"kinetic_generator",Direction.WEST);
        var box=put(h,3,1,1,"mfe",Direction.EAST);
        h.runAfterDelay(5,()->{
            h.assertTrue(box.energy()==250&&m.heat()==0,"manual shaft units");
            p.getFoodData().setFoodLevel(6);m.activate(p);
            h.assertTrue(m.heat()==0,"hunger cutoff");h.succeed();
        });
    }
    static IndustrialMachine hot(GameTestHelper h,int x,int y,int z,Direction output){
        var source=put(h,x,y,z,"rt_heat_generator",output);
        for(int i=0;i<6;i++)source.setItem(i,stack("rtg_pellet"));
        return source;
    }
    static void steel(GameTestHelper h) {
        hot(h,3,1,3,Direction.EAST);
        var furnace=put(h,4,1,3,"blast_furnace",Direction.WEST);
        furnace.setItem(INPUT,new ItemStack(Items.IRON_INGOT));
        furnace.setItem(FLUID,Stacks.filled("ic2:air",1000).copyWithCount(6));
        h.runAfterDelay(760,()->{
            h.assertTrue(furnace.heat()>48000&&furnace.progress()==0&&furnace.tank(0).amount()==6000,"full preheating cycle "+furnace.heat());
            expect(h,furnace,EMPTY,"fluid_cell",6);
        });
        h.runAfterDelay(6700,()->{
            h.assertTrue(furnace.progress()>5900&&furnace.getItem(OUT).isEmpty(),"6000 ticks per ingot "+furnace.progress());
        });
        h.runAfterDelay(6800,()->{
            expect(h,furnace,OUT,"steel_ingot",1);expect(h,furnace,OUT+1,"slag",1);
            h.assertTrue(furnace.tank(0).amount()==0,"6000 mB air consumed");h.succeed();
        });
    }
    static void ferment(GameTestHelper h) {
        hot(h,3,1,3,Direction.EAST);
        var m=put(h,4,1,3,"fermenter",Direction.WEST);
        m.tank(0).fill("ic2:biomass",1000,true);
        m.setItem(CAN,stack("fluid_cell",10));
        h.runAfterDelay(1575,()->{
            expect(h,m,OUT,"fertilizer",1);
            expect(h,m,FILLED,"fluid_cell",10);
            h.assertTrue(m.tank(0).amount()==500&&Stacks.fluid(m.getItem(FILLED)).equals("ic2:biogas"),"500 mB biomass -> 10 B biogas");
            h.succeed();
        });
    }
    static void conversion(GameTestHelper h) {
        var heater=put(h,2,1,3,"electric_heat_generator",Direction.EAST);
        heater.putEnergy(1000);
        for(int i=0;i<4;i++)heater.setItem(i,stack("coil"));
        put(h,3,1,3,"stirling_generator",Direction.WEST);
        var motor=put(h,2,1,6,"electric_kinetic_generator",Direction.EAST);
        motor.putEnergy(1000);
        motor.setItem(0,stack("electric_motor"));
        put(h,3,1,6,"kinetic_generator",Direction.WEST);
        h.runAfterDelay(8,()->{
            h.assertTrue(heater.energy()==960&&heater.heat()==40,"four coils, no sink");
            h.assertTrue(motor.energy()==750&&motor.heat()==1000,"1000 KU buffer");
            var storage=put(h,4,1,3,"batbox",Direction.EAST);
            var store=put(h,4,1,6,"batbox",Direction.EAST);
            h.runAfterDelay(48,()->{
                h.assertTrue(storage.energy()==500&&heater.energy()==0&&heater.heat()==0,"2 HU per EU "+storage.energy());
                h.assertTrue(store.energy()==1000&&motor.energy()==0&&motor.heat()==0,"4 KU per EU "+store.energy());h.succeed();
            });
        });
    }
    static void exchange(GameTestHelper h){
        var m=put(h,2,1,2,"liquid_heat_exchanger",Direction.EAST);
        var gen=put(h,3,1,2,"stirling_generator",Direction.WEST);
        var sink=put(h,4,1,2,"cesu",Direction.EAST);
        for(int i=0;i<10;i++)m.setItem(HeatSource.EXCHANGER+i,stack("heat_conductor"));
        m.setItem(FLUID,Stacks.filled("ic2:hot_coolant",1000));
        m.setItem(CAN,stack("fluid_cell"));
        h.runAfterDelay(210,()->{
            h.assertTrue(sink.energy()==10000&&m.tank(0).amount()==0&&m.tank(1).amount()==0,"20 HU/mB, 100 HU/t, 0.5 EU/HU "+sink.energy());
            h.assertTrue(Stacks.fluid(m.getItem(FILLED)).equals("ic2:coolant"),"cooled 1 B");
            h.succeed();
        });
    }
    static void solids(GameTestHelper h){
        var m=put(h,2,1,2,"solid_heat_generator",Direction.EAST);
        var gen=put(h,3,1,2,"stirling_generator",Direction.WEST);
        m.setItem(INPUT,new ItemStack(Items.COAL));
        h.runAfterDelay(410,()->{
            h.assertTrue(m.fuelRemaining()==0&&m.heat()==20,"burn into queue");
            var sink=put(h,4,1,2,"cesu",Direction.EAST);
            h.runAfterDelay(410,()->{
                h.assertTrue(sink.energy()==4000,"solid heater conservation "+sink.energy());
                h.succeed();
            });
        });
    }
}
