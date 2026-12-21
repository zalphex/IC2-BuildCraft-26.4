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


import static industry.buildcraft.Station.MJ;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.util.ProblemReporter;

/** Deliberately synthetic recipes are loaded only by the isolated RF test profile. */
final class PackChecks {
    static void macerate(GameTestHelper h){
        var level=h.getLevel();var map=level.recipeAccess().recipeMap();
        var recipe=level.recipeAccess().getRecipeFor(ProcessRecipe.TYPES.get("macerator"),
            new SingleRecipeInput(new ItemStack(Items.AMETHYST_SHARD,2)),level).orElseThrow().value();
        h.assertTrue(recipe.count()==2&&recipe.results().getFirst().count()==5,"external data");
        var roll=new Processing();
        var cu=new ItemStack(Items.COPPER_INGOT);
        h.assertTrue(roll.lookup(level,"metal_former_rolling",cu)==null,"no fallback when the priority recipe needs 2");
        var plate=roll.lookup(level,"metal_former_rolling",cu.copyWithCount(2));
        h.assertTrue(plate.cost()==2&&plate.product().is(ic("copper_plate"))&&plate.product().getCount()==3,"altered metal forming");
        var device=put(h,4,2,4,"macerator",Direction.NORTH);
        device.putEnergy(600);device.setItem(INPUT,new ItemStack(Items.AMETHYST_BLOCK,3));
        h.runAfterDelay(305,()->{
            h.assertTrue(device.getItem(OUT).is(item("minecraft:purple_dye"))&&device.getItem(OUT).getCount()==5&&
                device.getItem(INPUT).getCount()==1,"process amount");
            h.succeed();
        });
    }
    static void distribute(GameTestHelper h){
        var t=SiliconChecks.table(h,4,4);
        var box=FreightChecks.bin(h,5,4);
        t.setItem(0,new ItemStack(Items.OAK_LOG,3));t.setItem(1,new ItemStack(Items.SPRUCE_LOG,2));
        t.refresh();h.assertTrue(t.choices().isEmpty(),"overlap reused one log");
        t.setItem(2,new ItemStack(Items.BIRCH_LOG));t.refresh();
        h.assertTrue(t.choices().size()==1&&t.toggle(0)&&t.target()==64*MJ,"overlapping alternatives");
        t.setItem(3,new ItemStack(item("minecraft:blue_wool")));t.refresh();
        h.assertTrue(t.choices().size()==2&&t.choices().get(0).result().is(Items.BOOKSHELF),"same result");
        for(int i=0;i<2;i++)if(t.choices().get(i).cost()==82*MJ)t.toggle(i);
        var regs=h.getLevel().registryAccess();
        var nbt=t.saveCustomOnly(regs);
        t.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,regs,nbt));t.refresh();
        h.assertTrue(t.target()==64*MJ&&t.choices().size()==2,"first selection persisted");
        t.receiveLaser(64*MJ);
        h.runAfterDelay(3,()->{
            h.assertTrue(t.target()==82*MJ&&t.getItem(0).isEmpty()&&t.getItem(1).isEmpty()&&t.getItem(2).isEmpty()&&
                t.getItem(3).is(item("minecraft:blue_wool"))&&box.countItem(Items.BOOKSHELF)==2,"correct stack allocation");
            t.receiveLaser(82*MJ);
            h.runAfterDelay(3,()->{
                h.assertTrue(box.countItem(Items.BOOKSHELF)==4&&t.isEmpty()&&t.target()==0&&t.choices().size()==2,"second independent recipe");
                h.succeed();
            });
        });
    }
    static void rim(GameTestHelper h){
        var t=(IntegrationTable)bc(h,3,2,4,"integration_table");
        t.setItem(0,new ItemStack(Items.COMPASS));t.setItem(1,new ItemStack(Items.OAK_PLANKS,3));
        t.setItem(8,new ItemStack(Items.SPRUCE_PLANKS,2));t.setChanged();
        h.runAfterDelay(3,()->{
            h.assertTrue(t.target()==128*MJ,"rim matching");
            t.receiveLaser(128*MJ);
            h.runAfterDelay(3,()->{
                h.assertTrue(t.getItem(0).isEmpty()&&t.getItem(1).getCount()==1&&t.getItem(8).getCount()==1&&
                    t.getItem(9).is(Items.CLOCK),"center and rim consumption");
                h.succeed();
            });
        });
    }
    static void fluids(GameTestHelper h){
        var d=(Distiller)bc(h,5,2,3,"distiller");
        var engine=EngineChecks.engine(h,4,3,"combustion");
        h.assertTrue(engine.tank(0).fill("ic2:biogas",8,true)==8,"registered fuel");
        var dist=(Distiller)bc(h,4,2,5,"distiller");dist.accept(1024*MJ,false);
        h.assertTrue(dist.tank(0).fill("ic2:biomass",25,true)==25,"registered distill");
        var line=FactoryDevices.build(h,8,3);
        h.runAfterDelay(4,()->{
            var reg=h.getLevel().registryAccess();
            engine.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,reg,engine.saveCustomOnly(reg)));
            dist.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,reg,dist.saveCustomOnly(reg)));
            h.assertTrue(line[0].tank(0).fill("ic2:biomass",100,true)==100&&line[2].tank(0).fill("ic2:steam",50,true)==50,"custom exchange inputs");
            h.runAfterDelay(150,()->{
                h.assertTrue(engine.tank(0).amount()==0&&engine.tank(2).available("ic2:distilled_water")==2&&
                    engine.micro()+d.micro()==35*MJ,"8 x 2.5 t x 1.75 MJ "+(engine.micro()+d.micro()));
                h.assertTrue(dist.tank(1).available("ic2:biogas")==50&&dist.tank(2).available("minecraft:water")==20&&
                    dist.micro()==948*MJ,"distill and energy "+dist.micro());
                h.assertTrue(line[0].tank(1).available("ic2:distilled_water")==50&&line[2].tank(1).available("ic2:biogas")==50&&
                    line[0].tank(0).amount()==50&&line[2].tank(0).amount()==0,"limited cold/hot reaction");
                h.succeed();
            });
        });
    }
}
