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

final class CannerChecks {
    static void solid(GameTestHelper h){
        var m=put(h,1,1,1,"solid_canner");
        m.setItem(INPUT,stack("uranium"));
        m.setItem(SECOND,stack("fuel_rod"));
        m.putEnergy(400);
        var c=put(h,3,1,1,"canner");
        c.setItem(INPUT,new ItemStack(Items.CAKE));
        c.setItem(SECOND,stack("tin_can",11));
        c.putEnergy(800);
        h.runAfterDelay(10,()->{
            h.assertTrue(c.energy()==800&&c.progress()==0,"12 empty cans required");
            c.setItem(SECOND,stack("tin_can",12));
        });
        h.runAfterDelay(220,()->{
            expect(h,m,OUT,"uranium_fuel_rod",1);
            expect(h,c,OUT,"filled_tin_can",12);
            h.assertTrue(c.energy()==0&&m.energy()==0&&c.getItem(INPUT).isEmpty()&&m.getItem(SECOND).isEmpty(),"canning costs");
            h.succeed();
        });
    }
    static void liquid(GameTestHelper h){
        var m=put(h,1,1,1,"canner");
        m.putEnergy(1600);
        m.setItem(SECOND,stack("fluid_cell"));
        m.action(3,null);m.setItem(INPUT,stack("lapis_dust",8));m.changeFluid(false,1000);
        var distilled=put(h,4,1,4,"canner");
        distilled.putEnergy(1600);
        distilled.action(3,null);distilled.setItem(INPUT,stack("lapis_dust"));
        distilled.tank(0).fill("ic2:distilled_water",1000,true);
        h.runAfterDelay(30,()->{
            m.action(5,null);h.assertTrue(m.water()==1000,"forbid tank swap mid-batch");
        });
        h.runAfterDelay(205,()->{
            h.assertTrue(Stacks.fluid(m.getItem(OUT)).equals("ic2:coolant")&&m.water()==0&&m.getItem(INPUT).isEmpty(),"water + eight lapis + cell");
            h.assertTrue(distilled.tank(1).available("ic2:coolant")==1000,"distilled water + one lapis");
            distilled.action(5,null);distilled.action(2,null);distilled.setItem(SECOND,stack("fluid_cell"));
            m.action(1,null);m.setItem(SECOND,m.removeItem(OUT,1));
        });
        h.runAfterDelay(412,()->{
            h.assertTrue(Stacks.fluid(distilled.getItem(OUT)).equals("ic2:coolant")&&distilled.tank(0).amount()==0,"fill from switched input");
            h.assertTrue(m.tank(1).available("ic2:coolant")==1000&&Stacks.volume(m.getItem(OUT))==0,"drain to output");
            expect(h,m,OUT,"fluid_cell",1);h.succeed();
        });
    }
    static void bottler(GameTestHelper h){
        var b=put(h,1,1,1,"fluid_bottler");
        b.putEnergy(400);
        b.setItem(INPUT,new ItemStack(Items.WATER_BUCKET));b.setItem(SECOND,stack("fluid_cell"));
        h.runAfterDelay(105,()->{
            expect(h,b,OUT,"minecraft:bucket",1);
            h.assertTrue(b.water()==1000&&b.energy()==200,"single bottler tank, blocked output");
            b.removeItem(OUT,1);
        });
        h.runAfterDelay(210,()->{
            h.assertTrue(Stacks.fluid(b.getItem(OUT)).equals("minecraft:water")&&b.water()==0&&b.energy()==0,"fill cell");
            h.succeed();
        });
    }
    static void injector(GameTestHelper h){
        var r=put(h,3,1,3,"nuclear_reactor");
        put(h,4,1,3,"reactor_chamber");
        var c=put(h,5,1,3,"rci_lzh",Direction.EAST);
        c.putEnergy(2000);c.setItem(7,new ItemStack(Items.LAPIS_BLOCK,2));
        for(int i=0;i<2;i++){
            var stack=stack("lzh_condensator");ComponentItem.wear(stack,85000+i);r.setItem(i,stack);
        }
        h.runAfterDelay(10,()->{
            h.assertTrue(c.energy()==1000&&c.getItem(7).getCount()==1,"only >85% consumes a block and 1000 EU");
            h.assertTrue(ComponentItem.wear(r.getItem(0))==85000&&ComponentItem.wear(r.getItem(1))==0,"LZH injector");
            h.succeed();
        });
    }
}
