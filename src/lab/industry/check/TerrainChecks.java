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

import static industry.ic2.Terraformer.Program.*;
import net.minecraft.world.level.biome.Biomes;

final class TerrainChecks {
    static void sapling(GameTestHelper h){
        var level=h.getLevel();var p=h.absolutePos(new BlockPos(4,1,4));
        var tree=new Terrain.Tree();
        var generator=level.getChunkSource().getGenerator();
        var random=net.minecraft.util.RandomSource.create(1122);
        level.setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());
        h.assertTrue(!tree.place(level,generator,random,p),"cannot grow on stone");
        level.setBlockAndUpdate(p.below(),Blocks.GRASS_BLOCK.defaultBlockState());
        h.assertTrue(tree.place(level,generator,random,p),"must grow on grass");
        h.assertTrue(level.getBlockState(p).is(BuiltInRegistries.BLOCK.getValue(Identifier.parse("ic2:rubber_wood"))),"rubber log");
        h.succeed();
    }
    static void soil(GameTestHelper h){
        var w=h.getLevel();var p=h.absolutePos(new BlockPos(4,2,4));
        w.setBlockAndUpdate(p.below(2),Blocks.STONE.defaultBlockState());
        w.setBlockAndUpdate(p.above(4),Blocks.AIR.defaultBlockState());
        w.setBlockAndUpdate(p.below(),Blocks.SAND.defaultBlockState());
        w.setBlockAndUpdate(p,Blocks.SAND.defaultBlockState());
        h.assertTrue(Terraformer.apply(w,p,CULTIVATION)&&w.getBlockState(p.below()).is(Blocks.DIRT)&&w.getBlockState(p).is(Blocks.SAND),"work at bottom of sand "+w.getBlockState(p)+" / "+w.getBlockState(p.below())+" / "+w.getBlockState(p.above(3))+" / "+w.getBlockState(p.above(5)));
        h.assertTrue(Terraformer.apply(w,p,CULTIVATION)&&Terraformer.apply(w,p,CULTIVATION)&&w.getBlockState(p).is(Blocks.GRASS_BLOCK),"cultivate surface");
        h.assertTrue(Terraformer.apply(w,p,DESERTIFICATION)&&w.getBlockState(p.below()).is(Blocks.SAND),"first dry subsoil");
        h.assertTrue(Terraformer.apply(w,p,DESERTIFICATION)&&w.getBlockState(p).is(Blocks.SAND),"then dry surface");
        for(int i=0;i<2&&w.getBlockState(p).is(Blocks.SAND);i++)Terraformer.apply(w,p,IRRIGATION);
        h.assertTrue(w.getBlockState(p).is(Blocks.DIRT)&&w.getBlockState(p.below()).is(Blocks.DIRT),"irrigate two layers");
        h.assertTrue(Terraformer.apply(w,p.above(),FLATIFICATION)&&w.getBlockState(p.above()).is(Blocks.DIRT),"raise");
        h.assertTrue(Terraformer.apply(w,p,FLATIFICATION)&&w.getBlockState(p.above()).isAir(),"flatten");
        w.setBlockAndUpdate(p,Blocks.WATER.defaultBlockState());
        h.assertTrue(Terraformer.apply(w,p,CHILLING)&&w.getBlockState(p).is(Blocks.ICE),"ice");
        h.succeed();
    }
    static void fungus(GameTestHelper h){
        var w=h.getLevel();var p=h.absolutePos(new BlockPos(5,2,5));
        w.setBlockAndUpdate(p,Blocks.DIRT.defaultBlockState());
        w.setBlockAndUpdate(p.above(4),Blocks.AIR.defaultBlockState());
        var before=w.getBiome(p.east());
        h.assertTrue(Terraformer.apply(w,p,MUSHROOM)&&w.getBlockState(p).is(Blocks.MYCELIUM),"mycelium "+w.getBlockState(p)+" / "+w.getBlockState(p.above(3))+" / "+w.getBlockState(p.above(5)));
        h.assertTrue(w.getBiome(p).is(Biomes.MUSHROOM_FIELDS)&&w.getBiome(p.above(8)).is(Biomes.MUSHROOM_FIELDS)&&w.getBiome(p.east()).equals(before),"single column biome");
        h.assertTrue(Terraformer.apply(w,p,MUSHROOM)&&w.getBlockState(p.above()).getBlock() instanceof net.minecraft.world.level.block.MushroomBlock,"mushroom");
        h.succeed();
    }
    static void drain(GameTestHelper h){
        var m=put(h,4,1,4,"terraformer");
        m.setItem(INPUT,stack("chilling_tfbp"));m.putEnergy(2000);
        h.runAfterDelay(3,()->{
            h.assertTrue(m.energy()==0||m.energy()==1800,"charged 2000 EU on success or 200 EU on failure, got "+m.energy());
            h.succeed();
        });
    }
}
