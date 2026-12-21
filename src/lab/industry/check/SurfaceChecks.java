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
import net.minecraft.world.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.*;

final class SurfaceChecks {
    static void print(GameTestHelper h){
        var user=h.makeMockPlayer(GameType.SURVIVAL);var w=h.getLevel();var tool=stack("obscurator");Charge.set(tool,100000);
        user.setItemInHand(InteractionHand.MAIN_HAND,tool);
        var source=h.absolutePos(new BlockPos(4,2,4));var target=source.east();
        user.setPos(Vec3.atCenterOf(source.south()));
        w.setBlockAndUpdate(source,Blocks.GRASS_BLOCK.defaultBlockState());
        w.setBlockAndUpdate(target,((BlockItem)ic("red_wall")).getBlock().defaultBlockState());
        var side=new Obscuration.Scan(source,Direction.SOUTH,false,List.of(-1,0xff558855));
        h.assertTrue(Obscuration.capture(user,side)&&!Obscuration.capture(user,side)&&Charge.get(tool)==80000,"scan once");
        h.assertTrue(ToolChecks.hit(user,target,Direction.EAST)==InteractionResult.SUCCESS&&Charge.get(tool)==75000,"print cost");
        h.assertTrue(ToolChecks.hit(user,target,Direction.EAST)==InteractionResult.PASS&&Charge.get(tool)==75000,"identical print");
        w.setBlockAndUpdate(source,Blocks.DIAMOND_BLOCK.defaultBlockState());
        h.assertTrue(Obscuration.capture(user,new Obscuration.Scan(source,Direction.UP,false,List.of(-1))),"second sample");
        ToolChecks.hit(user,target,Direction.WEST);
        var entity=(Obscuration)w.getBlockEntity(target);var state=w.getBlockState(target);
        var restored=(Obscuration)BlockEntity.loadStatic(target,state,entity.saveWithFullMetadata(w.registryAccess()),w.registryAccess());
        h.assertTrue(Charge.get(tool)==50000&&restored.face(Direction.WEST).state().is(Blocks.DIAMOND_BLOCK)&&restored.face(Direction.WEST).face()==Direction.UP
            &&restored.face(Direction.EAST).state().is(Blocks.GRASS_BLOCK)&&restored.face(Direction.EAST).tints().equals(side.tints())&&restored.face(Direction.UP)==null,"six independent surfaces");
        var drops=Block.getDrops(state,w,target,entity,user,ItemStack.EMPTY);
        h.assertTrue(drops.size()==1&&drops.getFirst().is(ic("red_wall")),"restore painted block");
        h.assertTrue(!Obscuration.capture(user,new Obscuration.Scan(source.east(24),Direction.UP,false,List.of(-1))),"range");
        h.succeed();
    }
    static void cable(GameTestHelper h){
        var user=h.makeMockPlayer(GameType.SURVIVAL);var w=h.getLevel();var tool=stack("obscurator");Charge.set(tool,50000);
        var a=put(h,2,1,4,"batbox",Direction.EAST);put(h,3,1,4,"copper_cable");var b=put(h,4,1,4,"batbox",Direction.EAST);
        var pos=a.getBlockPos().east();var source=pos.north(2);
        w.setBlockAndUpdate(source,Blocks.BRICKS.defaultBlockState());
        user.setPos(Vec3.atCenterOf(pos.north()));user.setItemInHand(InteractionHand.MAIN_HAND,tool);
        h.assertTrue(Obscuration.capture(user,new Obscuration.Scan(source,Direction.NORTH,false,List.of(-1)))&&Foam.Covered.apply(w,pos),"sample");
        h.assertTrue(ToolChecks.hit(user,pos,Direction.UP)==InteractionResult.PASS&&Charge.get(tool)==30000,"soft foam");
        user.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.SAND));
        w.getBlockState(pos).useItemOn(user.getMainHandItem(),w,user,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false));
        user.setItemInHand(InteractionHand.MAIN_HAND,tool);
        h.assertTrue(ToolChecks.hit(user,pos,Direction.UP)==InteractionResult.SUCCESS&&Charge.get(tool)==25000,"printed");
        a.putEnergy(96);
        h.runAfterDelay(6,()->{
            h.assertTrue(w.getBlockEntity(pos) instanceof Obscuration e&&e.face(Direction.UP).state().is(Blocks.BRICKS)&&b.energy()==96,"printed cable active "+b.energy());
            user.setItemInHand(InteractionHand.MAIN_HAND,stack("red_painter"));ToolChecks.hit(user,pos,Direction.UP);
            h.assertTrue(w.getBlockEntity(pos)==null&&Foam.Covered.wire(w.getBlockState(pos)).is(((BlockItem)ic("copper_cable")).getBlock()),"paint clears printed cable");
            h.succeed();
        });
    }
}
