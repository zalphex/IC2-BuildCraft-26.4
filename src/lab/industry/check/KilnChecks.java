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
final class KilnChecks {
    static void structure(GameTestHelper h){
        var c=new BlockPos(4,2,4);
        for(var p:BlockPos.betweenClosed(c.offset(-1,-1,-1),c.offset(1,1,1)))if(!p.equals(c))
            put(h,p.getX(),p.getY(),p.getZ(),"refractory_bricks");
        var kiln=(CokeKiln)put(h,4,2,3,"coke_kiln",Direction.NORTH);
        var grate=put(h,4,1,4,"coke_kiln_grate",Direction.DOWN);
        var top=put(h,4,3,4,"coke_kiln_hatch",Direction.UP);
        top.setItem(INPUT,new ItemStack(Items.COAL));
        h.runAfterDelay(80,()->{
            h.assertTrue(kiln.formed()&&kiln.progress()>0,"3x3x3 shell built");
            h.setBlock(new BlockPos(3,3,5),Blocks.AIR);
        });
        h.runAfterDelay(110,()->{
            h.assertTrue(!kiln.formed()&&kiln.progress()==0,"missing brick invalidates shell");
            put(h,3,3,5,"refractory_bricks");
        });
        h.runAfterDelay(1930,()->{
            expect(h,kiln,OUT,"coke",1);
            h.assertTrue(grate.tank(0).available("ic2:creosote")==500&&top.getItem(INPUT).isEmpty(),"coal and creosote");
            kiln.setItem(OUT,ItemStack.EMPTY);top.setItem(INPUT,new ItemStack(Items.OAK_LOG));
        });
        h.runAfterDelay(3750,()->{
            expect(h,kiln,OUT,"minecraft:charcoal",1);
            h.assertTrue(grate.tank(0).available("ic2:creosote")==750&&grate.mayDrain(0,Direction.DOWN)&&!grate.mayDrain(0,Direction.NORTH),"log, grate direction");h.succeed();
        });
    }
}
