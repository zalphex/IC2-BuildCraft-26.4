package industry.check;

import industry.ic2.*;
import industry.buildcraft.*;
import static industry.ic2.Stacks.*;
import static industry.check.FactoryChecks.*;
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

final class LandscapeChecks {
    static void rules(GameTestHelper h){
        boolean selective=!Settings.rfPipes();
        h.assertTrue(Settings.oilInDimension("minecraft:overworld")!=selective&&
            Settings.oilInDimension("minecraft:the_nether")==selective&&!Settings.oilInDimension("minecraft:the_end"),"dimension includes");
        h.assertTrue(Settings.oilInDimension("factorychecks:extra")!=selective,"extra dimension");
        h.assertTrue(Settings.oilInBiome("minecraft:plains")&&Settings.oilInBiome("minecraft:nether_wastes")==selective&&
            !Settings.oilInBiome("minecraft:small_end_islands")&&Settings.oilInBiome("minecraft:desert")!=selective,"biome filters");
        var plan=new OilFields.Planner(5186916L);
        for(int i=0;i<24000;i++){
            int cx=i%240-120,cz=i/240-50;
            var p=plan.evaluate(cx,cz,"minecraft:plains");
            if(p==null)continue;
            h.assertTrue(plan.evaluate(cx,cz,"minecraft:the_end")==null,"excluded biome");
            String id=selective?"minecraft:nether_wastes":"minecraft:desert";
            var another=plan.evaluate(cx,cz,id);
            h.assertTrue(another!=null&&another.radius==p.radius&&another.spout==p.spout&&another.z==p.z,"RNG sequence after inclusion");
            h.assertTrue(plan.evaluate(cx,cz,selective?"minecraft:desert":"minecraft:nether_wastes")==null,"second layer");
            h.succeed();return;
        }
        h.fail("no candidate in 24,000 cells");
    }
}
