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
final class MiscChecks {
    static void spill(GameTestHelper h){
        var a=FluidPipeChecks.pipe(h,3,3,"bronze_pipe_medium");
        var b=FluidPipeChecks.pipe(h,7,3,"bronze_pipe_medium");
        var c=FluidPipeChecks.pipe(h,3,7,"steel_pipe_large");
        a.tank(0).fill("minecraft:water",1000,true);
        b.tank(0).fill("minecraft:water",1001,true);
        c.tank(0).fill("minecraft:water",3200,true);
        var w=h.getLevel();w.removeBlock(a.getBlockPos(),false);w.removeBlock(b.getBlockPos(),false);w.setBlockAndUpdate(c.getBlockPos(),Blocks.STONE.defaultBlockState());
        h.runAfterDelay(3,()->{
            h.assertTrue(w.isEmptyBlock(a.getBlockPos())&&w.getBlockState(b.getBlockPos()).is(Blocks.WATER)&&w.getBlockState(c.getBlockPos()).is(Blocks.STONE),"1000, 1001 and replacement block");
            h.succeed();
        });
    }
    static void utility(GameTestHelper h){
        var w=h.getLevel();var box=put(h,3,1,3,"batbox",Direction.UP);var item=stack("debug_item");
        box.setItem(DISCHARGE,item);
        h.assertTrue(TestMeter.advance(w,box.getBlockPos(),1000)==1000&&box.energy()==40000&&Charge.get(item)==Integer.MAX_VALUE,"infinite debug source");
        box.setItem(CHARGE,box.removeItem(DISCHARGE,1));
        h.assertTrue(TestMeter.advance(w,box.getBlockPos(),1000)==1000&&box.energy()==0,"debug sink");
        var furnace=put(h,5,1,6,"generator");var can=stack("filled_fuel_can");
        update(can,t->t.putInt("value",830));
        furnace.setItem(INPUT,can);
        h.assertTrue(furnace.burnValue(can)==1660&&TestMeter.advance(w,furnace.getBlockPos(),16)==16,"fuel can burn time");
        expect(h,furnace,INPUT,"empty_fuel_can",1);h.assertTrue(furnace.energy()>0,"generator consumed fuel");h.succeed();
    }
}
