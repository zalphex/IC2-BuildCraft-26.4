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

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;

final class FuelChecks {
    static void rubber(GameTestHelper h){
        var pos=new BlockPos(2,2,2);h.setBlock(pos,Blocks.FURNACE);
        var vanilla=h.getBlockEntity(pos,FurnaceBlockEntity.class);
        var electric=put(h,6,2,3,"electric_furnace");
        vanilla.setItem(0,stack("rubber_wood"));vanilla.setItem(1,stack("rubber_wood"));
        electric.setItem(INPUT,stack("rubber_wood"));electric.putEnergy(300);
        var wood=stack("rubber_wood");
        h.assertTrue(wood.is(net.minecraft.tags.ItemTags.LOGS)&&electric.burnValue(wood)==300,"rubber wood remains log and 300-tick fuel");
        h.runAfterDelay(206,()->{
            h.assertTrue(vanilla.getItem(2).is(Items.JUNGLE_LOG)&&vanilla.getItem(1).isEmpty(),"vanilla jungle log, got "+vanilla.getItem(2));
            expect(h,electric,OUT,"minecraft:jungle_log",1);
            h.succeed();
        });
    }
    static void values(GameTestHelper h){
        var m=put(h,4,1,6,"iron_furnace");
        for(var e:Map.of("rubber_sapling",80,"scrap",350,"scrap_box",3150,"coke",3200,
            "minecraft:sugar_cane",50,"minecraft:cactus",50,"minecraft:lava_bucket",2000).entrySet()){
            var fuel=stack(e.getKey());
            h.assertTrue(m.burnValue(fuel)==e.getValue()&&fuel.has(DataComponents.COOKING_FUEL),"burn value of "+e.getKey()+" was "+m.burnValue(fuel));
        }
        var cell=filled("minecraft:lava",1000);
        var batch=Craft.craft(h.getLevel(),2,1,List.of(stack("fluid_cell"),new ItemStack(Items.LAVA_BUCKET)),null);
        h.assertTrue(batch!=null,"missing lava recipe");
        h.assertTrue(ItemStack.isSameItemSameComponents(cell,batch.result())&&
            batch.remainder().get(0).isEmpty()&&batch.remainder().get(1).is(Items.BUCKET),"bench produces the same lava cell and returns the bucket");
        h.assertTrue(m.burnValue(cell)==2000,"full lava cell");
        var gen=put(h,6,1,6,"generator");
        h.assertTrue(!gen.canPlaceItem(INPUT,cell)&&!gen.canPlaceItem(INPUT,new ItemStack(Items.LAVA_BUCKET)),"solid generator rejects lava");
        fillCell(cell,"",0);
        h.assertTrue(m.burnValue(cell)==0&&!cell.has(DataComponents.COOKING_FUEL)&&cell.getCraftingRemainder()==null,"drained cell retains no fuel");
        fillCell(cell,"minecraft:water",500);
        h.assertTrue(!m.canPlaceItem(FUEL,cell)&&!cell.has(DataComponents.COOKING_FUEL),"water is not cooking fuel");
        h.succeed();
    }
    static void fires(GameTestHelper h){
        var iron=put(h,2,1,5,"iron_furnace");
        var p=new BlockPos(4,1,5);
        h.setBlock(p,Blocks.FURNACE);
        var furnace=h.getBlockEntity(p,FurnaceBlockEntity.class);
        var sticks=put(h,6,1,5,"iron_furnace");
        var gen=put(h,8,1,5,"generator");
        iron.setItem(INPUT,new ItemStack(Items.RAW_COPPER,4));
        iron.setItem(FUEL,filled("minecraft:lava",200));
        furnace.setItem(0,new ItemStack(Items.RAW_COPPER,4));
        furnace.setItem(1,filled("minecraft:lava",200));
        sticks.setItem(INPUT,new ItemStack(Items.RAW_COPPER,4));
        sticks.setItem(FUEL,stack("scrap"));
        gen.setItem(INPUT,stack("scrap_box"));
        h.runAfterDelay(5,()->{
            h.assertTrue(iron.fuelMax()==400&&gen.fuelMax()==787&&sticks.fuelMax()==350,"burn times "+iron.fuelMax()+", "+gen.fuelMax()+", "+sticks.fuelMax());
            h.assertTrue(ItemStack.isSameItemSameComponents(furnace.getItem(1),stack("fluid_cell")),"vanilla returns cell");
            expect(h,iron,FUEL,"fluid_cell",1);
            h.assertTrue(iron.canTakeItemThroughFace(FUEL,iron.getItem(FUEL),Direction.DOWN)&&volume(iron.getItem(FUEL))==0,"IC2 returns empty cell");
        });
        h.runAfterDelay(670,()->{
            expect(h,iron,OUT,"minecraft:copper_ingot",2);
            expect(h,sticks,OUT,"minecraft:copper_ingot",2);
            h.assertTrue(furnace.getItem(2).is(Items.COPPER_INGOT)&&furnace.getItem(2).getCount()==3,"longer burn in vanilla furnace");
            h.succeed();
        });
    }
}
