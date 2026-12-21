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


import java.time.LocalDate;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.*;
import static industry.ic2.Seasonal.*;

final class SeasonChecks {
    static void windows(GameTestHelper h){
        var start=LocalDate.of(2028,1,1);int april=0,october=0;
        for(int i=0;i<366;i++){
            var day=start.plusDays(i);
            switch(at(day)){
                case APRIL->{april++;h.assertTrue(day.getMonthValue()==4&&day.getDayOfMonth()<4,"April "+day);}
                case HALLOWEEN->{october++;h.assertTrue(day.getMonthValue()==10&&day.getDayOfMonth()>=30||day.getMonthValue()==11&&day.getDayOfMonth()==1,"October "+day);}
            }
        }
        h.assertTrue(april==3&&october==3&&APRIL.hoeWeight()==9001f&&REGULAR.hoeWeight()==5.01f,"calendar windows");
        h.assertTrue(HALLOWEEN.icon(2499)==ic("mining_laser")&&HALLOWEEN.icon(2500)==Items.ZOMBIE_HEAD
            &&HALLOWEEN.icon(3000)==Items.SKELETON_SKULL&&HALLOWEEN.icon(4500)==ic("nano_chestplate")
            &&HALLOWEEN.icon(5000)==ic("mining_laser")&&REGULAR.icon(3000)==ic("mining_laser"),"icon schedule");
        int selected=0,quantum=0;
        for(var type:List.of(EntityTypes.ZOMBIE,EntityTypes.SKELETON)){
            Mob mob=type.create(h.getLevel(),EntitySpawnReason.NATURAL);
            var engine=RandomSource.create(654321);var reference=RandomSource.create(654321);
            for(int i=0;i<1200;i++){
                h.assertTrue(!APRIL.equip(mob,engine)&&!REGULAR.equip(mob,engine),"ordinary spawns");
                boolean choose=reference.nextFloat()<.1f;
                h.assertTrue(HALLOWEEN.equip(mob,engine)==choose,"spawn roll");
                if(!choose)continue;
                selected++;
                boolean special=reference.nextFloat()<.1f;
                if(special)quantum++;
                String prefix=special?"quantum_":"nano_";
                h.assertTrue(mob.getItemBySlot(EquipmentSlot.HEAD).is(ic(prefix+"helmet"))&&mob.getItemBySlot(EquipmentSlot.CHEST).is(ic(prefix+"chestplate"))
                    &&mob.getItemBySlot(EquipmentSlot.LEGS).is(ic(prefix+"leggings"))&&mob.getItemBySlot(EquipmentSlot.FEET).is(ic(prefix+"boots")),"complete kit");
                for(var slot:EquipmentSlot.values())h.assertTrue(mob.getDropChances().byEquipment(slot)==0,"no seasonal equipment drops");
                h.assertTrue(mob.getMainHandItem().is(ic("nano_saber"))==(mob.getType()==EntityTypes.ZOMBIE),"saber only for zombies");
            }
        }
        h.assertTrue(selected>100&&quantum>0&&quantum<selected,"both kits");
        h.succeed();
    }
}
