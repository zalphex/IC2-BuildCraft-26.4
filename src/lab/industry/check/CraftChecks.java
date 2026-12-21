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
final class CraftChecks {
    static void tools(GameTestHelper h){
        var m=(Workbench)put(h,3,2,3,"industrial_workbench");m.placed(null,stack("industrial_workbench"));
        m.setItem(Workbench.LEFT,stack("tin_ingot",2));m.setItem(Workbench.RIGHT,stack("copper_plate"));
        h.assertTrue(m.craft(1).is(ic("tin_plate"))&&m.getItem(Workbench.HAMMER).getDamageValue()==1,"hammer wear and plate");
        var wire=m.craft(2);
        h.assertTrue(wire.is(ic("bare_copper_cable"))&&wire.getCount()==2&&m.getItem(Workbench.CUTTER).getDamageValue()==1,"wire cutting");
        m.setItem(4,new ItemStack(Items.OAK_LOG));m.setItem(9,new ItemStack(Items.OAK_LOG,2));
        h.assertTrue(m.craft(0).getCount()==4,"manual craft");
        expect(h,m,4,"minecraft:oak_log",2);
        m.action(0,null);expect(h,m,9,"minecraft:oak_log",2);
        var drop=stack("industrial_workbench");m.adjustDrop(drop,true);
        var another=(Workbench)put(h,4,2,3,"industrial_workbench");another.placed(null,drop);
        h.assertTrue(another.isEmpty(),"no duplicate tools");h.succeed();
    }
    static void batch(GameTestHelper h){
        var m=(Workbench)put(h,3,2,3,"batch_crafter");
        m.template(5,stack("tin_ingot"));m.template(8,stack("forge_hammer"));
        h.assertTrue(!m.canPlaceItem(6,stack("tin_ingot"))&&m.canPlaceItem(5,stack("tin_ingot")),"ingredient choice");
        m.setItem(5,stack("tin_ingot",3));m.setItem(8,stack("forge_hammer"));m.putEnergy(300);
        h.runAfterDelay(125,()->{
            expect(h,m,OUT,"tin_plate",3);expect(h,m,5,"tin_ingot",0);
            h.assertTrue(m.getItem(8).getDamageValue()==3&&m.energy()==60,"offset grid with tool remainder");h.succeed();
        });
    }
    static void balance(GameTestHelper h){
        var m=(Workbench)put(h,3,2,3,"batch_crafter");
        for(int i:new int[]{0,1,3,4})m.template(i,new ItemStack(Items.OAK_PLANKS));
        m.setItem(4,new ItemStack(Items.OAK_PLANKS,12));m.putEnergy(240);
        h.runAfterDelay(122,()->{
            expect(h,m,OUT,"minecraft:crafting_table",3);
            h.assertTrue(m.energy()==0&&m.getItem(4).isEmpty(),"balanced input");h.succeed();
        });
    }
    static void uu(GameTestHelper h){
        var m=(Workbench)put(h,3,2,3,"uu_assembly_bench");
        m.template(1,stack("matter"));m.setItem(1,stack("matter"));m.putEnergy(80);
        h.assertTrue(Workbench.assemblyRecipes()==41&&m.preview(0).is(Items.OAK_LOG)&&!m.canPlaceItem(UPGRADE,stack("overclocker_upgrade")),"fixed 3x3 UU");
        h.runAfterDelay(42,()->{
            expect(h,m,OUT,"minecraft:oak_log",8);h.succeed();
        });
    }
}
