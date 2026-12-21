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

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.GameType;

final class ChargeChecks {
    static void click(GameTestHelper h){
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        var inv=p.getInventory();
        var battery=stack("re_battery");
        Charge.set(battery,1000);
        p.setItemInHand(InteractionHand.MAIN_HAND,battery);
        var empty=stack("re_battery");var full=stack("re_battery");Charge.set(full,20);
        var drill=stack("drill");var stacked=stack("re_battery",2);var adv=stack("advanced_scanner");
        var pack=stack("batpack");Charge.set(pack,3);
        inv.setItem(1,empty);inv.setItem(2,full);inv.setItem(3,drill);inv.setItem(4,stacked);inv.setItem(5,adv);inv.setItem(6,pack);
        battery.getItem().use(h.getLevel(),p,InteractionHand.MAIN_HAND);
        h.assertTrue(Charge.get(battery)==600&&Charge.get(empty)==200&&Charge.get(drill)==200&&Charge.get(full)==20&&Charge.get(stacked)==0
            &&Charge.get(adv)==0&&Charge.get(pack)==3,"manual transfer limits and tiers");
        battery.getItem().use(h.getLevel(),p,InteractionHand.MAIN_HAND);
        h.assertTrue(Charge.get(battery)==400&&Charge.get(empty)==200&&Charge.get(drill)==400,"charged cell is not a consumer");
        Charge.set(empty,0);
        h.assertTrue(ItemStack.isSameItemSameComponents(empty,stacked)&&empty.getMaxStackSize()==16,"discharged items can stack again");
        h.succeed();
    }
    static void auto(GameTestHelper h){
        if(h.getLevel().getGameTime()%10!=0){h.runAfterDelay(1,()->auto(h));return;}
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        var inv=p.getInventory();
        var charger=stack("charging_re_battery");Charge.set(charger,1000);
        p.setItemInHand(InteractionHand.OFF_HAND,charger);
        var other=stack("charging_re_battery");
        var cell=stack("re_battery");Charge.set(cell,50);
        var drill=stack("drill");
        p.setItemInHand(InteractionHand.MAIN_HAND,drill);
        inv.setItem(1,other);inv.setItem(2,cell);
        for(int mode=0;mode<3;mode++){
            charger.getItem().inventoryTick(charger,h.getLevel(),p,EquipmentSlot.OFFHAND);
            int next=mode==2?178:78;
            h.assertTrue(Charge.get(charger)==950-next&&Charge.get(drill)==100&&Charge.get(cell)==next&&Charge.get(other)==0,"shared rate & target in mode "+mode);
            charger.getItem().use(h.getLevel(),p,InteractionHand.OFF_HAND);
        }
        h.assertTrue(data(charger).getIntOr("mode",-1)==0,"three modes");
        h.runAfterDelay(1,()->{
            charger.getItem().inventoryTick(charger,h.getLevel(),p,EquipmentSlot.OFFHAND);
            h.assertTrue(Charge.get(charger)==772,"tier one only charges once in ten ticks");h.succeed();
        });
    }
}
