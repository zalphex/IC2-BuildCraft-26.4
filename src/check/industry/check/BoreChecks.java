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
import net.minecraft.world.level.block.entity.ChestBlockEntity;
final class BoreChecks {
    static void well(GameTestHelper h){
        h.setBlock(4,0,5,Blocks.BEDROCK);
        h.setBlock(4,1,5,Blocks.STONE);
        h.setBlock(4,2,5,Blocks.DIRT);
        h.setBlock(5,5,5,Blocks.CHEST);
        var well=(Bore)bc(h,4,5,5,"mining_well");
        well.accept(47*MJ,false);
        h.runAfterDelay(4,()->{
            h.assertTrue(well.paid()==47*MJ&&well.length()==3&&h.getBlockState(new BlockPos(4,3,5)).is(BuildCraft.block("mining_tube")),"partial well "+well.paid()+" "+well.length());
            var loaded=(Bore)restore(h,well);
            h.assertTrue(loaded.paid()==47*MJ&&loaded.target().equals(well.getBlockPos().below(3)),"drill reload");
            well.accept(81*MJ,false);
            h.runAfterDelay(4,()->{
                var chest=h.getBlockEntity(new BlockPos(5,5,5),ChestBlockEntity.class);
                h.assertTrue(chest.countItem(Items.DIRT)==1&&chest.countItem(Items.COBBLESTONE)==1,"well drops "+chest.getItem(0)+" "+chest.getItem(1));
                h.assertTrue(well.length()==0&&well.micro()==0&&well.complete()&&h.getBlockState(new BlockPos(4,0,5)).is(Blocks.BEDROCK),"bedrock");
                h.succeed();
            });
        });
    }
    static void retract(GameTestHelper h){
        h.setBlock(3,0,5,Blocks.OBSIDIAN);
        Bore well=(Bore)bc(h,3,5,5,"mining_well");
        well.accept(500*MJ,false);
        h.runAfterDelay(4,()->{
            h.assertTrue(well.paid()==500*MJ&&well.length()==5,"hard rock");
            var p=well.getBlockPos();h.getLevel().removeBlock(p,false);
            for(int i=1;i<5;i++)h.assertTrue(h.getLevel().isEmptyBlock(p.below(i)),"tube left behind "+i);
            h.succeed();
        });
    }
    private static void box(GameTestHelper h){
        for(int x=2;x<=7;x++)for(int z=2;z<=7;z++){
            h.setBlock(x,0,z,Blocks.STONE);
            if(x==2||x==7||z==2||z==7)h.setBlock(x,1,z,Blocks.GLASS);
        }
    }
    static void pump(GameTestHelper h){
        box(h);
        h.setBlock(4,1,4,BuildCraft.block("oil"));
        h.setBlock(4,1,5,BuildCraft.block("oil"));
        h.setBlock(4,1,6,BuildCraft.block("oil"));
        var pump=(Bore)bc(h,4,4,4,"pump");var tank=(Tank)bc(h,5,4,4,"tank");
        pump.accept(29*MJ,false);
        h.runAfterDelay(7,()->{
            h.assertTrue(pump.micro()==0&&pump.paid()==9*MJ&&tank.amount()==2000&&h.getBlockState(new BlockPos(4,1,4)).is(BuildCraft.block("oil")),
                "outermost oil first, tank "+tank.amount()+", prepaid "+pump.paid());
            pump.accept(MJ,false);
            h.runAfterDelay(4,()->{
                h.assertTrue(tank.tank(0).available("buildcraft:oil")==3000&&pump.complete()&&pump.length()==0,"pumped oil and retraction");
                h.succeed();
            });
        });
    }
    static void infinite(GameTestHelper h){
        box(h);
        for(int x=4;x<=5;x++)for(int z=4;z<=5;z++)h.setBlock(x,1,z,Blocks.WATER);
        var pump=(Bore)bc(h,4,4,4,"pump");
        pump.accept(50*MJ,false);
        h.runAfterDelay(9,()->{
            h.assertTrue(pump.infinite()&&pump.water()==5000&&pump.micro()==0,"infinite pool");
            for(int x=4;x<=5;x++)for(int z=4;z<=5;z++)h.assertTrue(h.getBlockState(new BlockPos(x,1,z)).getFluidState().isSource(),"water consumed");
            h.succeed();
        });
    }
    static void isolate(GameTestHelper h){
        box(h);
        for(int i=3;i<=6;i++)h.setBlock(i,1,4,BuildCraft.block("oil"));
        Bore pump=(Bore)bc(h,3,4,4,"pump");
        h.runAfterDelay(3,()->{
            h.setBlock(4,1,4,Blocks.GLASS);pump.accept(10*MJ,false);
            h.runAfterDelay(4,()->{
                var reachable=h.getBlockState(new BlockPos(3,1,4)).getFluidState().isSource();
                h.assertTrue(pump.tank(0).amount()==(reachable?0:1000)&&h.getBlockState(new BlockPos(5,1,4)).getFluidState().isSource()&&h.getBlockState(new BlockPos(6,1,4)).getFluidState().isSource(),
                    "drained across blocked pipe, total="+pump.tank(0).amount()+" reachable="+reachable+" at 5="+h.getBlockState(new BlockPos(5,1,4))+" at 6="+h.getBlockState(new BlockPos(6,1,4)));
                h.succeed();
            });
        });
    }
}
