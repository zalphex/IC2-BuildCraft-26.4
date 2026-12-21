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


import static net.minecraft.core.Direction.*;

final class WakeChecks {
    static void signal(GameTestHelper h){
        var e=(Engine)bc(h,3,2,4,"stirling_engine",EAST);
        e.setItem(0,new ItemStack(Items.COAL));
        var target=(Distiller)bc(h,4,2,4,"distiller");
        var idle=put(h,6,2,2,"induction_furnace");
        h.setBlock(6,1,2,Blocks.REDSTONE_BLOCK);
        h.runAfterDelay(48,()->{
            h.assertTrue(!e.running()&&!e.getItem(0).isEmpty()&&target.micro()==0&&idle.energy()==0,"no spontaneous consumption");
            EngineChecks.turnOn(h,3,4);idle.putEnergy(12);
        });
        h.runAfterDelay(49,()->{
            h.assertTrue(e.fuelRemaining()==1600&&e.getItem(0).isEmpty(),"wake on next tick, burn="+e.fuelRemaining());
            h.assertTrue(idle.energy()==11,"pre-existing redstone signal must be noticed on first EU");
        });
        h.runAfterDelay(50,()->{
            h.assertTrue(target.micro()==Station.MJ,"first delivery before periodic recheck");
            h.setBlock(3,1,4,Blocks.AIR);h.setBlock(6,1,2,Blocks.AIR);
        });
        h.runAfterDelay(51,()->{
            h.assertTrue(target.micro()==Station.MJ&&e.fuelRemaining()==1598,"falling edge stops output but not a burning coal");
            h.assertTrue(idle.energy()==10,"induction stops when the signal is removed");
            EngineChecks.turnOn(h,3,4);
        });
        h.runAfterDelay(52,()->{
            h.assertTrue(target.micro()>=2*Station.MJ,"second rising edge");
            h.succeed();
        });
    }
    static void eject(GameTestHelper h){
        var m=put(h,4,2,4,"macerator");
        var first=FreightChecks.bin(h,5,4);var second=FreightChecks.bin(h,3,4);
        var eject=stack("ejector_upgrade");
        Upgrade.direct(eject,EAST);m.setItem(UPGRADE,eject);
        h.runAfterDelay(100,()->m.setItem(OUT,stack("tin_dust",3)));
        h.runAfterDelay(101,()->{
            h.assertTrue(first.countItem(ic("tin_dust"))==1&&second.isEmpty(),"first item on the tick after output appeared");
            Upgrade.direct(m.getItem(UPGRADE),WEST);
        });
        h.runAfterDelay(102,()->{
            h.assertTrue(first.countItem(ic("tin_dust"))==1&&second.countItem(ic("tin_dust"))==1,"immediate response to a direction change");
            m.removeItemNoUpdate(UPGRADE);
        });
        h.runAfterDelay(110,()->{
            expect(h,m,OUT,"tin_dust",1);
            h.assertTrue(first.countItem(ic("tin_dust"))==1&&second.countItem(ic("tin_dust"))==1,"stops when removed");
            h.succeed();
        });
    }
}
