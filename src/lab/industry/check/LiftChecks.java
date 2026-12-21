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

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.BlockState;

final class LiftChecks {
    private static double touch(GameTestHelper h,BlockPos start,double speed,ItemStack feet,boolean sneak){
        var entity=h.makeMockPlayer(GameType.SURVIVAL);
        var p=h.absolutePos(start);
        entity.setPos(p.getX()+.95,p.getY()+.1,p.getZ()+.5);
        entity.setItemSlot(EquipmentSlot.FEET,feet);
        entity.setDeltaMovement(0,speed,0);
        entity.setShiftKeyDown(sneak);
        entity.applyEffectsFromBlocks(entity.position(),entity.position());
        return entity.getDeltaMovement().y;
    }
    static void shaft(GameTestHelper h){
        var post=new BlockPos(4,1,6);
        for(int i=0;i<5;i++)put(h,4,1+i,6,"iron_fence");
        var first=put(h,3,1,6,"magnetizer",Direction.EAST);
        var last=put(h,4,1,5,"magnetizer",Direction.SOUTH);
        first.putEnergy(80);last.putEnergy(60);
        var state=h.getLevel().getBlockState(h.absolutePos(post));
        h.assertTrue(state.getValue(FenceBlock.WEST)&&state.getValue(FenceBlock.NORTH),"both drives connect");
        var top=post.above(3);
        double raised=touch(h,top,.49,ItemStack.EMPTY,false);
        h.assertTrue(raised==.5&&first.energy()==79&&last.energy()==59,"one shared 2 EU impulse per tick "+raised+" "+first.energy()+"/"+last.energy());
        var metal=touch(h,top,1.48,new ItemStack(Items.COPPER_BOOTS),false);
        h.assertTrue(metal==1.5,"copper boots "+metal);
        double brake=touch(h,top,-.4,stack("nano_boots"),true);
        h.assertTrue(brake==-.4&&first.energy()==77&&last.energy()==57,"sneak descent "+brake);
        h.setBlock(post.east(),Blocks.OAK_FENCE);
        state=h.getLevel().getBlockState(h.absolutePos(post));
        h.assertTrue(!state.getValue(FenceBlock.WEST)&&!state.getValue(FenceBlock.NORTH)&&state.getValue(FenceBlock.EAST),"horizontal fence takes precedence");
        h.assertTrue(touch(h,top,0,ItemStack.EMPTY,false)==0&&first.energy()==77,"branch interrupts lift");
        h.setBlock(post.east(),Blocks.STONE);
        state=h.getLevel().getBlockState(h.absolutePos(post));
        h.assertTrue(state.getValue(FenceBlock.WEST)&&!state.getValue(FenceBlock.EAST),"solid block cannot trap rider");
        first.takeEnergy(77);
        h.assertTrue(touch(h,top,0,stack("quantum_boots"),false)>.075&&last.energy()==55,"single remaining drive supplies all energy");
        h.succeed();
    }
}
