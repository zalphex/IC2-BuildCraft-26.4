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
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
final class FieldChecks {
    static void link(GameTestHelper h){
        var a=(Teleporter)put(h,2,1,4,"teleporter");var b=(Teleporter)put(h,8,1,4,"teleporter");
        var one=put(h,2,1,3,"batbox",Direction.NORTH);var two=put(h,2,1,5,"mfe",Direction.SOUTH);
        var remote=stack("frequency_transmitter");a.connect(h.getLevel(),null,remote);b.connect(h.getLevel(),null,remote);
        h.assertTrue(a.target().equals(b.getBlockPos())&&((Teleporter)copy(h,b)).target().equals(a.getBlockPos()),"two way link and save");
        one.putEnergy(300);two.putEnergy(10000);h.setBlock(new BlockPos(1,1,4),Blocks.REDSTONE_BLOCK);
        h.setBlock(new BlockPos(9,1,4),Blocks.REDSTONE_BLOCK);
        var item=h.spawnItem(Items.DIAMOND,new Vec3(2.5,2.1,4.5));item.setItem(new ItemStack(Items.DIAMOND,64));
        item.setDeltaMovement(Vec3.ZERO);
        h.runAfterDelay(6,()->{
            h.assertTrue(item.getX()>b.getBlockPos().getX()&&b.cooldown()>0,"entity moved, destination protection");
            int cost=(int)(500*Math.pow(16,.7));
            h.assertTrue(one.energy()==0&&two.energy()==10300-cost,"exhausted smaller battery first");
            h.succeed();
        });
    }
    static void lamp(GameTestHelper h){
        h.setBlock(new BlockPos(2,1,2),Blocks.STONE);
        var lamp=(FieldDevice)put(h,2,2,2,"luminator_flat",Direction.UP);
        lamp.putEnergy(5);lamp.toggle(ItemStack.EMPTY);
        h.runAfterDelay(10,()->h.assertTrue(lamp.energy()==2&&lamp.running(),"quarter EU"));
        h.runAfterDelay(23,()->{
            h.assertTrue(lamp.energy()==0&&!lamp.running(),"power exhausted");
            var battery=stack("re_battery");Charge.set(battery,10000);
            lamp.toggle(battery);
            h.assertTrue(copy(h,lamp).energy()==10000&&Charge.get(battery)==0,"manual capacity");
            h.setBlock(new BlockPos(2,1,2),Blocks.AIR);
            h.assertTrue(h.getBlockState(new BlockPos(2,2,2)).isAir(),"support removed");h.succeed();
        });
    }
    static void coil(GameTestHelper h){
        var m=put(h,4,2,4,"tesla_coil");m.putEnergy(4000);
        h.setBlock(new BlockPos(4,1,4),Blocks.REDSTONE_BLOCK);
        h.setBlock(new BlockPos(6,1,4),Blocks.STONE);h.setBlock(new BlockPos(7,1,4),Blocks.STONE);
        var protectedPig=h.spawnWithNoFreeWill(EntityTypes.PIG,6,2,4);
        var pig=h.spawnWithNoFreeWill(EntityTypes.PIG,7,2,4);
        protectedPig.setItemSlot(EquipmentSlot.HEAD,stack("hazmat_helmet"));protectedPig.setItemSlot(EquipmentSlot.CHEST,stack("hazmat_chestplate"));
        protectedPig.setItemSlot(EquipmentSlot.LEGS,stack("hazmat_leggings"));protectedPig.setItemSlot(EquipmentSlot.FEET,stack("rubber_boots"));
        h.runAfterDelay(36,()->{
            h.assertTrue(Protection.sealed(protectedPig)&&protectedPig.getHealth()==protectedPig.getMaxHealth()&&pig.getHealth()<pig.getMaxHealth()&&m.energy()<400,"coil shock, protected pig immune");h.succeed();
        });
    }
}
