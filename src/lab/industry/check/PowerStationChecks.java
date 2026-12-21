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
final class PowerStationChecks {
    static void pad(GameTestHelper h){
        var m=put(h,3,1,3,"chargepad_batbox",Direction.DOWN);
        var p=LabPlayers.survival(h);
        var battery=stack("re_battery");
        var high=stack("advanced_re_battery");
        p.getInventory().setItem(0,battery);p.getInventory().setItem(1,high);
        var pos=m.getBlockPos();
        p.setNoGravity(true);p.setPos(pos.getX()+.5,pos.getY()+.9375,pos.getZ()+.5);
        m.putEnergy(512);
        h.runAfterDelay(5,()->{
            int n=Charge.get(battery);
            h.assertTrue(n>=128&&n<=192&&n%64==0&&Charge.get(high)==0&&m.energy()+n==512,"tier 1 pad "+n+" "+Charge.get(high)+" "+m.energy());
            h.assertTrue(m.redstoneOutput()==15,"pad engaged");
            var cesu=put(h,6,1,3,"chargepad_cesu",Direction.DOWN);
            cesu.putEnergy(256);
            var q=cesu.getBlockPos();p.setPos(q.getX()+.5,q.getY()+.9375,q.getZ()+.5);
            p.getInventory().setItem(0,ItemStack.EMPTY);
            h.runAfterDelay(5,()->{
                h.assertTrue(Charge.get(high)==256&&cesu.energy()==0&&m.redstoneOutput()==0,"tier 2 pad "+Charge.get(high));
                h.succeed();
            });
        });
    }
    static void safeTransport(GameTestHelper h){
        int i=0;
        for(String name:List.of("wooden_storage_box","iron_storage_box","bronze_storage_box","steel_storage_box","iridium_storage_box")){
            int n=new int[]{27,45,45,63,126}[i];
            var store=put(h,1+i,1,1,name);
            h.assertTrue(store.getContainerSize()==n&&store.getSlotsForFace(Direction.DOWN).length==n,"storage "+name);
            store.setItem(n-1,new ItemStack(Items.COPPER_INGOT,57));
            var portable=stack(name);
            store.adjustDrop(portable,false);
            var copy=put(h,1+i,1,3,name);copy.placed(null,portable);
            expect(h,copy,n-1,"minecraft:copper_ingot",57);
            i++;
        }
        i=0;
        for(String name:List.of("bronze_tank","iron_tank","steel_tank","iridium_tank")){
            int n=new int[]{32000,32000,128000,1024000}[i];
            var tank=put(h,1+i,1,6,name);
            h.assertTrue(tank.tank(0).fill("ic2:coolant",2000000,true)==n,"tank "+name);
            var filled=stack(name);tank.adjustDrop(filled,false);
            var copy=put(h,1+i,1,8,name);copy.placed(null,filled);
            h.assertTrue(copy.tank(0).available("ic2:coolant")==n,name+" packed");
            h.assertTrue(Transport.insert(copy.itemHandler(Direction.UP),new ItemStack(Items.BUCKET),1,true)==0,"no hidden item slots");
            i++;
        }
        h.succeed();
    }
    static void condensator(GameTestHelper h){
        var core=put(h,3,1,3,"nuclear_reactor");
        var machine=put(h,4,1,3,"rci_rsh",Direction.EAST);
        machine.putEnergy(2000);machine.setItem(0,new ItemStack(Items.REDSTONE_BLOCK,2));
        for(int i=0;i<2;i++){
            var stack=stack("rsh_condensator");ComponentItem.wear(stack,17000+i);core.setItem(i,stack);
        }
        h.runAfterDelay(10,()->{
            h.assertTrue(machine.energy()==1000&&machine.getItem(0).getCount()==1,"only the damaged one");
            h.assertTrue(ComponentItem.wear(core.getItem(0))==17000&&ComponentItem.wear(core.getItem(1))==0,"RSH threshold");
            h.succeed();
        });
    }
    static void iridium(GameTestHelper h){
        var graph=MatterIndex.get(h.getLevel());
        h.assertTrue(graph.value(stack("iridium_ore"))==12000&&graph.value(stack("iridium_shard"))==1333,"predefined values "+graph.value(stack("iridium_ore")));
        h.assertTrue(graph.value(stack("iridium"))>12000,"iridium plate derived from materials");
        h.succeed();
    }
}
