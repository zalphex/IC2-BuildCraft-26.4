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

final class ProductionChecks {
    static void displays(GameTestHelper h){
        var auto=(AutoBench)bc(h,3,2,4,"autoworkbench");
        var laser=(AdvancedTable)bc(h,7,2,4,"advanced_crafting_table");
        var privateTank=bc(h,9,2,4,"tank");
        privateTank.tank(0).fill("buildcraft:oil",1800,true);
        for(Station target:List.of(auto,laser)){
            h.assertTrue(ProductionView.of(target).bench()&&ProductionView.of(target).result().isEmpty(),"empty bench");
            target.template(1,new ItemStack(Items.OAK_PLANKS));
            target.template(4,new ItemStack(Items.OAK_PLANKS));
        }
        laser.setItem(0,new ItemStack(Items.OAK_PLANKS,52));
        var unrelated=new net.minecraft.nbt.CompoundTag();
        ProductionView.of(privateTank).write(unrelated);
        h.assertTrue(unrelated.isEmpty(),"no unrelated information");
        h.runAfterDelay(3,()->{
            h.assertTrue(laser.receiveLaser(125*Station.MJ)==125*Station.MJ,"partial laser");
            for(Station target:List.of(auto,laser)){
                var data=new net.minecraft.nbt.CompoundTag();ProductionView.of(target).write(data);
                var view=ProductionView.read(data);
                h.assertTrue(view.bench()&&view.result().is(Items.STICK)&&view.result().getCount()==4,"output "+data);
                h.assertTrue(view.materials().size()==1&&view.materials().getFirst().getCount()==2&&view.materials().getFirst().is(Items.OAK_PLANKS),"merged inputs "+data);
                h.assertTrue(view.energy()==(target==auto?0:375*Station.MJ),"energy delta");
            }
            h.assertTrue(laser.getItem(0).getCount()==52,"no mutation");
            laser.receiveLaser(375*Station.MJ);
            h.assertTrue(ProductionView.of(laser).energy()==0,"no energy line when paid");
            h.succeed();
        });
    }
}
