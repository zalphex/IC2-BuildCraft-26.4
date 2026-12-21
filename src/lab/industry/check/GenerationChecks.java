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
final class GenerationChecks {
    static void nature(GameTestHelper h){
        h.setTime(6000);
        var w=h.getLevel();
        var sun=put(h,1,2,1,"solar_panel");var shade=put(h,4,2,1,"solar_panel");
        var still=put(h,8,2,1,"solar_distiller");
        var wind=put(h,1,3,7,"wind_generator");var water=put(h,6,2,7,"water_generator");
        // Test structures have a barrier roof. Open two columns to the real skylight.
        for(int x:new int[]{1,8})w.setBlockAndUpdate(h.absolutePos(new BlockPos(x,6,1)),Blocks.AIR.defaultBlockState());
        for(int x=2;x<=6;x++)for(int z=0;z<=3;z++)h.setBlock(x,3,z,Blocks.STONE);
        for(int i=-1;i<=1;i++)for(int k=-1;k<=1;k++)for(int j=-1;j<=1;j++){
            if(i!=0||k!=0||j!=0)h.setBlock(6+i,2+j,7+k,Blocks.WATER);
        }
        still.setItem(FLUID,new ItemStack(Items.WATER_BUCKET));
        still.setItem(CAN,stack("fluid_cell"));still.tank(1).fill("ic2:distilled_water",999,true);
        h.runAfterDelay(155,()->{
            h.assertTrue(sun.energy()>0,"sky "+Environment.sunlight(w,sun.getBlockPos().above())+" light "+w.getDefaultClockTime());
            h.assertTrue(water.energy()==4,"ambient water "+water.energy());
            h.assertTrue(wind.energy()>0||wind.getBlockPos().getY()<=0,"wind at "+wind.getBlockPos()+" "+wind.energy());
            expect(h,still,EMPTY,"minecraft:bucket",1);
            expect(h,still,FILLED,"ic2:fluid_cell",1);
            h.assertTrue(fluid(still.getItem(FILLED)).equals("ic2:distilled_water"),"distilled cell");
            h.assertTrue(still.tank(0).amount()+still.tank(1).amount()==999,"conservation");
            int period=Environment.distillationPeriod(w,still.getBlockPos());
            h.assertTrue(still.duration()==period,"biome period "+still.duration());
            h.assertTrue(Environment.sunlight(w,shade.getBlockPos().above())<Environment.sunlight(w,sun.getBlockPos().above()),"shade affects output");
            h.succeed();
        });
    }
    static void fuel(GameTestHelper h){
        var w=h.getLevel();
        var mill=put(h,2,1,2,"water_generator");var bucket=new ItemStack(Items.WATER_BUCKET);
        h.assertTrue(Transport.insert(mill.itemHandler(Direction.UP),bucket,1,true)==0,"watermill automation defaults off");
        mill.setItem(INPUT,bucket);
        var semi=put(h,5,1,2,"semifluid_generator");
        semi.tank(0).fill("ic2:biogas",10,true);semi.putEnergy(32000);
        var rt=put(h,8,1,2,"rt_generator");
        for(int i=0;i<6;i++)rt.setItem(i,stack("rtg_pellet"));
        var heat=put(h,5,1,6,"fluid_heat_generator",Direction.WEST);heat.tank(0).fill("ic2:biogas",30,true);
        var stirling=put(h,4,1,6,"stirling_generator",Direction.EAST);
        h.runAfterDelay(5,()->{
            expect(h,mill,INPUT,"minecraft:bucket",1);expect(h,mill,OUT,"minecraft:air",0);
            h.assertTrue(mill.energy()==4&&mill.fuelRemaining()>490&&mill.fuelRemaining()<500,"bucket consumed once");
            h.assertTrue(semi.tank(0).amount()==10&&semi.fuelRemaining()==0,"no loss while full");
            semi.takeEnergy(32000);
            h.assertTrue(rt.energy()>=4*32&&rt.energy()<=6*32,"six pellets "+rt.energy());
        });
        h.runAfterDelay(32,()->{
            h.assertTrue(semi.tank(0).amount()==0&&semi.energy()==320,"10mB biogas -> 320 EU, got "+semi.energy());
            h.assertTrue(stirling.sent()==0&&heat.tank(0).amount()==30,"no load no heat loss");
            var out=put(h,3,1,6,"batbox",Direction.WEST);
            h.runAfterDelay(32,()->{
                h.assertTrue(heat.tank(0).amount()==20&&out.energy()>0,"32 HU/t for 10 mB/s "+heat.tank(0).amount()+" "+out.energy());
                h.succeed();
            });
        });
    }
    static void creative(GameTestHelper h){
        var source=put(h,3,1,1,"creative_generator");
        var out=put(h,4,1,1,"batbox",Direction.EAST);
        String[] names={"mv_transformer","hv_transformer","ev_transformer"};
        int[] packets={512,2048,8192};
        var trans=new IndustrialMachine[3];
        for(int i=0;i<3;i++){
            trans[i]=put(h,1,1,3+i*2,names[i],Direction.EAST);
            h.assertTrue(trans[i].tier()==3+i&&trans[i].outputTier()==2+i,"down tier");
            trans[i].action(3,null);
        }
        h.runAfterDelay(4,()->{
            h.assertTrue(source.sent()==320&&out.energy()>=3*320,"ten normal packets per tick");
            for(int i=0;i<3;i++){
                var t=trans[i];
                h.assertTrue(t.tier()==i+2&&t.outputTier()==i+3&&t.energyCapacity()==packets[i]*2,"up tier "+t.id);
            }
            h.succeed();
        });
    }
    static void induction(GameTestHelper h){
        var furnace=put(h,4,1,3,"induction_furnace");
        h.setBlock(3,1,3,Blocks.REDSTONE_BLOCK);
        h.setBlock(5,0,3,Blocks.STONE);
        h.setBlock(new BlockPos(5,1,3),Blocks.COMPARATOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.WEST));
        furnace.putEnergy(10000);
        h.runAfterDelay(724,()->{
            h.assertTrue(furnace.heat()>=720&&furnace.progress()==0&&furnace.comparator()==1,"induction heat "+furnace.heat());
            h.assertTrue(h.getBlockState(new BlockPos(5,1,3)).getValue(BlockStateProperties.POWERED),"comparator refreshed by heat "+h.getBlockState(new BlockPos(5,1,3))+" facing "+furnace.getBlockState());
            furnace.setItem(INPUT,new ItemStack(Items.RAW_COPPER));furnace.setItem(SECOND,stack("tin_dust"));
        });
        h.runAfterDelay(910,()->{
            expect(h,furnace,OUT,"minecraft:copper_ingot",1);expect(h,furnace,OUT+1,"ic2:tin_ingot",1);
            h.succeed();
        });
    }
    static void thermal(GameTestHelper h){
        var m=put(h,2,1,2,"thermal_centrifuge");
        m.setItem(INPUT,stack("clay_dust",4));m.putEnergy(30000);
        var recycler=put(h,7,1,3,"recycler");
        recycler.setItem(INPUT,new ItemStack(Items.STICK,2));recycler.putEnergy(100);
        h.runAfterDelay(120,()->{
            expect(h,recycler,INPUT,"minecraft:air",0);expect(h,recycler,OUT,"minecraft:air",0);
            h.assertTrue(m.progress()==0&&m.heat()>=118&&m.targetHeat()==250,"preheat");
        });
        h.runAfterDelay(410,()->{
            h.assertTrue(m.progress()>=158&&m.heat()>=250,"500-tick processing after 250 heat "+m.progress());
        });
        h.runAfterDelay(754,()->{
            expect(h,m,OUT,"ic2:silicon_dioxide_dust",1);
            h.assertTrue(m.heat()<250&&m.progress()==0,"cool down");
            h.succeed();
        });
    }
}
