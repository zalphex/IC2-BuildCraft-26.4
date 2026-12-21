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

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import static net.minecraft.world.InteractionHand.*;

final class InventoryChecks {
    private static void limit(GameTestHelper h,int cap,String names){
        for(String name:names.split(" ")){
            var item=stack(name);
            h.assertTrue(!item.isEmpty()&&item.getMaxStackSize()==cap,"limit "+name+" "+item.getMaxStackSize()+" expected "+cap);
        }
    }
    static void stackSizes(GameTestHelper h){
        limit(h,1,"barrel empty_mug cold_coffee_mug coffee_mug dark_coffee_mug booze_mug tool_box containment_box crystal_memory filled_fuel_can");
        limit(h,1,"rotor_wood rotor_carbon rotor_steel rotor_iron rotor_bronze crop_seed_bag weeding_trowel cropnalyzer");
        limit(h,1,"wrench wrench_new electric_wrench treetap electric_treetap blank_tfbp cultivation_tfbp meter wind_meter remote frequency_transmitter");
        limit(h,8,"reinforced_door");
        limit(h,16,"dynamite dynamite_sticky re_battery advanced_re_battery energy_crystal lapotron_crystal charging_re_battery");
        limit(h,64,"carbon_boat rubber_boat broken_rubber_boat electric_boat uranium_fuel_rod mox_fuel_rod tin_can filled_tin_can fluid_cell");
        if(net.neoforged.fml.ModList.get().isLoaded("buildcraft")){
            limit(h,1,"buildcraft:wrench buildcraft:gate_copier buildcraft:list buildcraft:fragile_fluid_shard");
            limit(h,16,"buildcraft:blueprint buildcraft:template buildcraft:single_schematic buildcraft:map_location buildcraft:water_gelifier");
        }
        h.succeed();
    }
    static void food(GameTestHelper h){
        var p=LabPlayers.survival(h);
        var inv=p.getInventory();var nutrition=p.getFoodData();
        for(int i=0;i<36;i++)inv.setItem(i,new ItemStack(Items.COBBLESTONE,64));
        var meal=stack("filled_tin_can",8);
        p.setItemInHand(OFF_HAND,meal);
        nutrition.setFoodLevel(17);nutrition.setSaturation(0);
        inv.setItem(3,stack("tin_can",62));
        h.assertTrue(!meal.use(h.getLevel(),p,OFF_HAND).consumesAction()&&meal.getCount()==8&&nutrition.getFoodLevel()==17,"no room for three tins");
        inv.setItem(34,stack("tin_can",63));
        h.assertTrue(meal.use(h.getLevel(),p,OFF_HAND).consumesAction()&&meal.getCount()==5&&nutrition.getFoodLevel()==20,"opened exactly three cans");
        h.assertTrue(inv.getItem(3).getCount()==64&&inv.getItem(34).getCount()==64&&nutrition.getSaturationLevel()==18,"returned every tin and restored saturation");
        h.assertTrue(!meal.use(h.getLevel(),p,OFF_HAND).consumesAction()&&meal.getCount()==5,"already fed");
        h.succeed();
    }
    static void boxes(GameTestHelper h){
        var pos=h.absolutePos(new BlockPos(4,1,4));h.setBlock(4,0,4,Blocks.STONE);
        var area=new AABB(pos).inflate(3);
        int n=0;
        for(var mode:List.of(GameType.SURVIVAL,GameType.CREATIVE)){
            var p=LabPlayers.connect(h,mode);
            p.snapTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5,0,0);
            var held=stack("scrap_box",3);p.setItemInHand(MAIN_HAND,held);
            h.assertTrue(held.use(h.getLevel(),p,MAIN_HAND).consumesAction()&&held.getCount()==(mode==GameType.SURVIVAL?2:3),"box count "+mode);
            var drops=h.getLevel().getEntitiesOfClass(ItemEntity.class,area);
            h.assertTrue(drops.size()==++n&&drops.stream().noneMatch(e->e.getItem().is(ic("scrap_box"))||e.getItem().isEmpty()),"unpacked into world "+drops);
        }
        h.succeed();
    }
}
