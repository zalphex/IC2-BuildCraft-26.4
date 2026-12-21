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
final class MatterIndexChecks {
    static void values(GameTestHelper h){
        var index=MatterIndex.get(h.getLevel());
        var cobble=stack("minecraft:cobblestone");
        double stone=index.value(stack("minecraft:stone"));
        System.out.println("IC2: "+index.available()+" finite UU values, stone="+stone+" iron="+index.value(stack("minecraft:iron_ingot")));
        h.assertTrue(index.available()>300&&Math.abs(index.buckets(cobble)-.00001)<.000000001,"base resource and derived values");
        h.assertTrue(stone>0&&stone<=15.0,"smelting cost of stone");
        h.assertTrue(Math.abs(index.value(stack("crushed_iron"))-(107.27283597727642+14)/2)<1E-8&&index.value(stack("iron_dust"))<75&&index.value(stack("steel_ingot"))<75,"ore processing and blast furnace");
        h.assertTrue(index.pattern(stack("minecraft:bedrock")).isEmpty(),"unscannable");h.succeed();
    }
}
