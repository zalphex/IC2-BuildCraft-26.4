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

import java.time.*;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;

final class ChocolateChecks {
    static void calendar(GameTestHelper h){
        int days=0;
        for(var mode:Settings.Celebration.values()){
            int on=0;
            for(var d=LocalDate.of(2028,1,1);d.getYear()==2028;d=d.plusDays(1)){
                if(mode.active(d)){
                    if(mode==Settings.Celebration.DAY_ONLY)h.assertTrue(d.getMonthValue()==12&&d.getDayOfMonth()>=24&&d.getDayOfMonth()<=26,"date "+d);
                    if(mode==Settings.Celebration.MONTH)h.assertTrue(d.getMonthValue()==12,"month "+d);
                    on++;
                }
                days++;
            }
            int target=switch(mode){case DISABLED->0;case DAY_ONLY->3;case MONTH->31;case ENABLED->366;};
            h.assertTrue(on==target,"holiday "+mode+" matched "+on);
        }
        h.assertTrue(days==1464,"calendar coverage");
        var gases=TagKey.create(Registries.FLUID,Identifier.parse("c:lighter_than_air"));
        int n=0,vapour=0;
        for(var spec:FluidCatalog.all())if(spec.mod().equals("buildcraft")){
            var fluid=BuiltInRegistries.FLUID.getOptional(Identifier.parse(spec.id())).orElseThrow();
            h.assertTrue(fluid.defaultFluidState().is(gases)==spec.gas(),"inconsistent gas tag "+spec.id());
            h.assertTrue(Tank.gaseous(spec.id())==spec.gas()&&spec.density()!=0&&spec.density()<0==spec.gas(),"inconsistent material "+spec.id());
            if(spec.gas())vapour++;
            n++;
        }
        h.assertTrue(n==30&&vapour==(Settings.chocolate()?0:10),"BC fluids "+n+" gases "+vapour);
        h.succeed();
    }
    static void holiday(GameTestHelper h){
        h.assertTrue(Settings.chocolate(),"festival enabled");
        var spec=FluidCatalog.spec("buildcraft:fuel_gaseous_heat_2");
        h.assertTrue(spec.color()==14076304&&spec.density()==300&&!spec.gas()&&spec.rules().mapRGB()==13614990,"warm white chocolate");
        var syrup=SpillChecks.fluid(spec.id());
        for(int y=1;y<=4;y++)SpillChecks.cell(h,3,y,6);
        h.setBlock(3,0,6,Blocks.STONE);h.setBlock(3,3,6,syrup);
        var lower=(Tank)bc(h,7,2,5,"tank");
        var upper=(Tank)bc(h,7,3,5,"tank");
        h.runAfterDelay(3,()->{
            var side=industry.ic2.Transport.fluids(h.getLevel(),upper.getBlockPos(),Direction.UP);
            try(var tx=net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()){
                int n=side.insert(0,industry.ic2.Transport.fluid(spec.id()),1300,tx);
                h.assertTrue(n==1300,"insert "+n);tx.commit();
            }
        });
        h.runAfterDelay(37,()->{
            var world=h.getLevel();var p=h.absolutePos(new BlockPos(3,3,6));
            h.assertTrue(world.isEmptyBlock(p.above())&&world.getBlockState(p.below(2)).is(syrup.getBlock()),"chocolate falls");
            h.assertTrue(lower.tank(0).amount()==1300&&upper.tank(0).amount()==0&&upper.amount()==1300,"liquid uses lowest tank");
            h.succeed();
        });
    }
}
