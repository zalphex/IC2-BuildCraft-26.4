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

final class DepositChecks {
    static void distribution(GameTestHelper h){
        var rng=net.minecraft.util.RandomSource.create(147258369L);
        for(var mode:OreSettings.Distribution.values()){
            for(int span=1;span<=4064;span++){
                for(int n=0;n<3;n++){
                    int offset=mode.offset(rng,span);
                    h.assertTrue(offset>=0&&offset<span,"height out of range "+mode+" span "+span);
                }
            }
            int[] heights=new int[65];long total=0;
            for(int r=0;r<65536;r++){
                int y=mode.offset(rng,65);heights[y]++;total+=y;
            }
            double mean=total/65536d;
            switch(mode){
                case UNIFORM->h.assertTrue(Math.abs(32-mean)<.3&&Math.abs(heights[0]-heights[32])<200,"uniform");
                case REVRAMP->h.assertTrue(mean>41&&heights[0]*15<heights[60],"rising");
                case RAMP->h.assertTrue(mean<23&&heights[64]*15<heights[4],"falling");
                case TRIANGLE,SMOOTH->h.assertTrue(Math.abs(mean-32)<.3&&heights[0]*12<heights[32],"central concentration");
            }
        }
        var a=new RetroGeneration.Scale(0f,1f,2f,3f,false);var b=new RetroGeneration.Scale(1f,0f,4f,1f,true);
        var c=a.merge(b);
        h.assertTrue(a.below(b)&&b.below(a)&&!c.below(a)&&!c.below(b)&&c.tin()==4&&c.uranium()==3&&c.iridium(),"monotonic generation");
        h.succeed();
    }
    static void options(GameTestHelper h){
        var w=h.getLevel();var config=RetroGeneration.target(w);
        h.assertTrue(config.uranium()==0&&!config.iridium()&&config.trees()==0&&config.tin()>0&&config.lead()==config.tin(),"dimension blacklist, switches "+config);
        var key=Identifier.parse("ic2:ore_tin");
        var feature=(net.minecraft.world.level.levelgen.feature.AbstractOreFeature)w.registryAccess().lookupOrThrow(Registries.FEATURE).getOptional(key).orElseThrow();
        h.assertTrue(feature.size()==10,"override native vein size "+feature.size());
        var placed=w.registryAccess().lookupOrThrow(Registries.PLACED_FEATURE).getOptional(key).orElseThrow();
        h.assertTrue(placed.placement().stream().anyMatch(x->x instanceof OreSettings.Scatter s&&s.ore()==OreSettings.Ore.TIN),"selected placement");
        var reg=w.registryAccess().lookupOrThrow(Registries.PLACED_FEATURE);
        var generator=w.getChunkSource().getGenerator();
        var context=new net.minecraft.world.level.levelgen.placement.PlacementContext(w,generator,Optional.of(reg.getOptional(Identifier.parse("ic2:ore_iridium_large")).orElseThrow()));
        h.assertTrue(!new Terrain.Overworld().shouldPlace(context,w.getRandom(),BlockPos.ZERO),"disabled rare deposits");
        h.succeed();
    }
    static void nativeFeatures(GameTestHelper h){
        var w=h.getLevel();var registry=w.registryAccess().lookupOrThrow(Registries.FEATURE);
        String[] keys={"lead","tin","uranium","iridium_large","iridium_small"};int[] sizes={4,6,3,3,2};
        for(int i=0;i<keys.length;i++){
            var id=Identifier.parse("ic2:ore_"+keys[i]);
            var feature=(net.minecraft.world.level.levelgen.feature.AbstractOreFeature)registry.getOptional(id).orElseThrow();
            h.assertTrue(feature.size()==sizes[i]&&feature.discardChanceOnAirExposure()==(i>=3?1f:0f),"native feature "+id);
        }
        h.assertTrue(RetroGeneration.updated(w)==0&&RetroGeneration.pending(w)==0,"old terrain off by default");
        h.succeed();
    }
}
