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

final class DescriptionChecks {
    private static String text(GameTestHelper h,ItemStack s){
        var lines=s.getTooltipLines(Item.TooltipContext.of(h.getLevel()),null,TooltipFlag.NORMAL);
        return lines.stream().map(net.minecraft.network.chat.Component::getString).reduce("",(a,b)->a+"\n"+b);
    }
    private static void has(GameTestHelper h,ItemStack s,String... values){
        String details=text(h,s);
        for(String value:values)h.assertTrue(details.contains(value),s+" missing "+value+" in "+details);
    }
    static void describe(GameTestHelper h){
        var world=h.getLevel();int checked=0;
        for(var item:BuiltInRegistries.ITEM){
            if(!BuiltInRegistries.ITEM.getKey(item).getNamespace().equals("ic2"))continue;
            var s=new ItemStack(item);var before=s.copy();
            text(h,s);
            h.assertTrue(ItemStack.matches(before,s),"tooltip changed "+s);
            checked++;
        }
        h.assertTrue(checked>=500,"missing items "+checked);
        has(h,stack("copper_cable"),IC2Profile.classic()?"32":"128","0.2");
        has(h,stack("glass_fibre_cable"),"0.025");
        has(h,stack("pump_lv"),"640");has(h,stack("pump_mv"),"2560");
        has(h,stack("steel_pipe_large"),"9600");
        has(h,stack("lv_transformer"),"32","128");
        var battery=stack("mfsu");update(battery,t->t.putInt("energy",32109));
        has(h,battery,IC2Profile.classic()?"10000000":"40000000","32109");
        has(h,stack("iridium_storage_box"),"126");
        var freq=stack("frequency_transmitter");String blank=text(h,freq);
        update(freq,t->t.store("ic2_target",BlockPos.CODEC,new BlockPos(313,-39,608)));
        h.assertTrue(!text(h,freq).equals(blank),"blank target");has(h,freq,"313","-39","608");
        var store=(PatternMachine)put(h,4,1,3,"pattern_storage");
        h.assertTrue(store.record(stack("minecraft:stone")),"record stone");
        var disk=stack("crystal_memory");
        store.setItem(SECOND,disk);store.action(2,null);
        var recorded=store.getItem(SECOND);
        double value=data(recorded).getDoubleOr("ic2_uu_buckets",-1);
        h.assertTrue(PatternMachine.disk(recorded).is(Items.STONE)&&value==MatterIndex.get(world).buckets(new ItemStack(Items.STONE))&&value>0,"stored matter price "+value);
        has(h,recorded,new ItemStack(Items.STONE).getHoverName().getString(),"B");
        System.out.println("IC2_ITEM_DETAILS "+checked+" items, "+value+" B");
        h.succeed();
    }
}
