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

import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.material.*;
import net.minecraft.world.level.block.state.BlockState;

final class SpillChecks {
    static BlockState fluid(String id){
        return BuiltInRegistries.FLUID.getOptional(Identifier.parse(id)).orElseThrow().defaultFluidState().createLegacyBlock();
    }
    static void cell(GameTestHelper h,int x,int y,int z){
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
            if((i!=0||j!=0)&&x+i>=0&&x+i<=10)h.setBlock(x+i,y,z+j,Blocks.STONE);
        }
    }
    static void stream(GameTestHelper h){
        var oil=fluid("buildcraft:oil");
        for(int x=0;x<=10;x++){
            cell(h,x,2,4);h.setBlock(x,1,4,Blocks.STONE);
        }
        for(int x=1;x<10;x++)h.setBlock(x,2,4,Blocks.AIR);
        var p=new BlockPos(1,2,4);
        h.setBlock(p,oil);
        var w=h.getLevel();var at=h.absolutePos(p);
        h.assertTrue(oil.getBurnOdds(w,at,Direction.UP)==200&&fluid("buildcraft:oil_residue").getIgniteOdds(w,at,Direction.UP)==0,"crude burns, residue does not");
        h.runAfterDelay(85,()->{
            for(int i=0;i<6;i++){
                var state=w.getBlockState(at.east(i));
                h.assertTrue(state.is(oil.getBlock())&&state.getValue(LiquidBlock.LEVEL)==i&&state.getFluidState().isSource()==(i==0),"crude distance "+i+" "+state);
            }
            h.assertTrue(w.isEmptyBlock(at.east(6)),"six crude quanta");
            h.setBlock(p,Blocks.AIR);
            h.runAfterDelay(135,()->{
                for(int i=0;i<7;i++)h.assertTrue(w.isEmptyBlock(at.east(i)),"flow decay "+i);
                h.succeed();
            });
        });
    }
    static void ceiling(GameTestHelper h){
        var gas=fluid("buildcraft:fuel_gaseous_heat_2");
        for(int x=0;x<=10;x++)for(int z=0;z<=10;z++){
            h.setBlock(x,4,z,Blocks.STONE);h.setBlock(x,3,z,Blocks.STONE);
        }
        var p=new BlockPos(1,3,2);
        for(int i=0;i<=8;i++)h.setBlock(p.east(i),Blocks.AIR);
        for(int i=1;i<=6;i++)h.setBlock(p.east(8).south(i),Blocks.AIR);
        h.setBlock(p,gas);
        for(int y=1;y<=4;y++)cell(h,3,y,7);
        h.setBlock(3,5,7,Blocks.STONE);h.setBlock(3,3,7,Blocks.AIR);h.setBlock(3,4,7,Blocks.AIR);
        h.setBlock(3,1,7,fluid("ic2:steam"));
        h.runAfterDelay(36,()->{
            var at=h.absolutePos(p);var w=h.getLevel();
            var end=w.getBlockState(at.east(8).south(3));
            h.assertTrue(end.is(gas.getBlock())&&end.getValue(LiquidBlock.LEVEL)==11&&!end.getFluidState().isSource(),"gas travels eleven steps "+end);
            h.assertTrue(w.isEmptyBlock(at.east(8).south(4)),"gas distance");
            h.assertTrue(w.getFluidState(h.absolutePos(new BlockPos(3,4,7))).is(fluid("ic2:steam").getFluidState().getType()),"steam flows up");
            h.assertTrue(w.isEmptyBlock(h.absolutePos(new BlockPos(3,0,7))),"steam does not spill down");
            h.succeed();
        });
    }
    static void density(GameTestHelper h){
        for(int x:new int[]{2,5,8}){
            for(int y=1;y<=3;y++)cell(h,x,y,5);
            h.setBlock(x,0,5,Blocks.STONE);
            h.setBlock(x,1,5,Blocks.WATER);
            h.setBlock(x,2,5,fluid(x==2?"buildcraft:oil":x==5?"buildcraft:oil_residue":"ic2:pahoehoe_lava"));
        }
        h.runAfterDelay(32,()->{
            var w=h.getLevel();var p=h.absolutePos(new BlockPos(2,1,5));
            h.assertTrue(w.getFluidState(p).is(Fluids.WATER),"light oil floats");
            h.assertTrue(w.getFluidState(p.east(3)).is(fluid("buildcraft:oil_residue").getFluidState().getType()),"dense residue displaces water");
            h.assertTrue(w.getBlockState(p.east(6).above()).is(Stacks.ic("basalt") instanceof BlockItem b?b.getBlock():Blocks.AIR),"pahoehoe plus water");
            h.succeed();
        });
    }
}
