package industry.check;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.core.Direction.WEST;
import static net.minecraft.core.Direction.NORTH;
import static net.minecraft.core.Direction.UP;
import static net.minecraft.core.Direction.DOWN;
import static industry.check.FactoryChecks.bs;

final class WrenchChecks {
    private static final int BOTH=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE;
    private static ServerPlayer user(GameTestHelper h,BlockPos p){
        var player=LabPlayers.survival(h);
        player.snapTo(p.getX()+.5,p.getY(),p.getZ()+2.5,180,18);
        player.setItemInHand(MAIN_HAND,bs("wrench"));
        player.setShiftKeyDown(true);
        return player;
    }
    private static BlockHitResult hit(BlockPos p){
        return new BlockHitResult(Vec3.atCenterOf(p).relative(SOUTH,.5),SOUTH,p,false);
    }
    private static InteractionResult click(ServerPlayer player,BlockPos p){
        return player.getMainHandItem().useOn(new UseOnContext(player,MAIN_HAND,hit(p)));
    }
    private static BlockState turn(GameTestHelper h,ServerPlayer player,BlockPos p){
        var old=h.getLevel().getBlockState(p);
        var result=click(player,p);
        var fresh=h.getLevel().getBlockState(p);
        h.assertTrue(result.consumesAction()&&fresh!=old&&!fresh.isAir(),"rotate "+old+" -> "+fresh+" "+result);
        return fresh;
    }
    static void turns(GameTestHelper h){
        var w=h.getLevel();var p=h.absolutePos(new BlockPos(4,2,4));
        var player=user(h,p);
        w.setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());
        for(var block:List.of(Blocks.PISTON,Blocks.STICKY_PISTON,Blocks.DISPENSER,Blocks.DROPPER,
                Blocks.OBSERVER,Blocks.END_ROD,Blocks.SHULKER_BOX,Blocks.DYED_SHULKER_BOX.red())){
            w.setBlock(p,block.defaultBlockState().setValue(FACING,EAST),BOTH);
            for(var face:List.of(SOUTH,DOWN,WEST,NORTH,UP,EAST)){
                var result=turn(h,player,p);
                h.assertTrue(result.is(block)&&result.getValue(FACING)==face,"six-way "+result+" vs "+face);
            }
        }
        var locked=Blocks.PISTON.defaultBlockState().setValue(EXTENDED,true);
        w.setBlock(p,locked,BOTH);
        h.assertTrue(click(player,p)==InteractionResult.FAIL&&w.getBlockState(p)==locked,"extended piston");
        w.setBlock(p,Blocks.STONE.defaultBlockState(),BOTH);
        h.assertTrue(click(player,p)==InteractionResult.PASS,"ordinary stone");
        for(var block:List.of(Blocks.OAK_FENCE_GATE,Blocks.REPEATER,Blocks.COMPARATOR,Blocks.CARVED_PUMPKIN,
                Blocks.JACK_O_LANTERN,Blocks.GLAZED_TERRACOTTA.blue(),Blocks.ANVIL,Blocks.ENDER_CHEST,
                Blocks.FURNACE,Blocks.CHEST,Blocks.SKELETON_WALL_SKULL,Blocks.OAK_TRAPDOOR,Blocks.OAK_STAIRS)){
            var initial=block.defaultBlockState().setValue(HORIZONTAL_FACING,EAST);
            w.setBlock(p,initial,BOTH);
            boolean flips=block==Blocks.OAK_TRAPDOOR||block==Blocks.OAK_STAIRS;
            for(var face:List.of(SOUTH,WEST,NORTH,EAST)){
                var result=turn(h,player,p);
                h.assertTrue(result.is(block)&&result.getValue(HORIZONTAL_FACING)==face,"horizontal "+result+" vs "+face);
                if(flips)h.assertTrue(result.getValue(HALF)!=initial.getValue(HALF),"inverted "+result);
            }
            if(flips)h.assertTrue(turn(h,player,p).getValue(HALF)==initial.getValue(HALF),"back to original half");
        }
        for(var block:List.of(Blocks.OAK_SIGN,Blocks.BANNER.green(),Blocks.SKELETON_SKULL)){
            w.setBlock(p,block.defaultBlockState().setValue(ROTATION_16,15),BOTH);
            var te=w.getBlockEntity(p);
            h.assertTrue(turn(h,player,p).getValue(ROTATION_16)==0&&turn(h,player,p).getValue(ROTATION_16)==1
                &&te!=null&&w.getBlockEntity(p)==te,"16-angle spin, preserve data "+block);
        }
        w.setBlock(p,Blocks.HOPPER.defaultBlockState().setValue(FACING_HOPPER,EAST),BOTH);
        var hopper=(HopperBlockEntity)w.getBlockEntity(p);hopper.setItem(2,new ItemStack(Items.COPPER_INGOT,41));
        for(var face:List.of(SOUTH,WEST,NORTH,DOWN,EAST)){
            var result=player.gameMode.useItemOn(player,w,player.getMainHandItem(),MAIN_HAND,hit(p));
            h.assertTrue(result.consumesAction()&&w.getBlockState(p).getValue(FACING_HOPPER)==face
                &&w.getBlockEntity(p)==hopper&&hopper.getItem(2).getCount()==41,"survival shift-use hopper "+w.getBlockState(p)+" "+result);
        }
        h.assertTrue(player.getMainHandItem().getCount()==1,"reusable wrench");h.succeed();
    }
    static void pairs(GameTestHelper h){
        var w=h.getLevel();var p=h.absolutePos(new BlockPos(4,2,4));
        var player=user(h,p);
        w.setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());
        for(var door:List.of(Blocks.OAK_DOOR,((BlockItem)industry.ic2.Stacks.ic("reinforced_door")).getBlock())){
            var lower=door.defaultBlockState().setValue(DOUBLE_BLOCK_HALF,DoubleBlockHalf.LOWER)
                .setValue(DOOR_HINGE,DoorHingeSide.LEFT).setValue(HORIZONTAL_FACING,EAST);
            w.setBlock(p,lower,BOTH);w.setBlock(p.above(),lower.setValue(DOUBLE_BLOCK_HALF,DoubleBlockHalf.UPPER),BOTH);
            turn(h,player,p.above());
            for(var part:List.of(p,p.above())){
                var state=w.getBlockState(part);
                h.assertTrue(state.is(door)&&state.getValue(HORIZONTAL_FACING)==SOUTH
                    &&state.getValue(DOOR_HINGE)==DoorHingeSide.RIGHT,"door from upper "+state);
            }
            turn(h,player,p);
            h.assertTrue(w.getBlockState(p.above()).getValue(HORIZONTAL_FACING)==WEST
                &&w.getBlockState(p).getValue(DOOR_HINGE)==DoorHingeSide.RIGHT,"door from lower");
        }
        w.removeBlock(p,false);
        for(var block:List.of(Blocks.CHEST,Blocks.TRAPPED_CHEST)){
            var a=block.defaultBlockState().setValue(CHEST_TYPE,ChestType.LEFT).setValue(HORIZONTAL_FACING,NORTH);
            var q=p.relative(ChestBlock.getConnectedDirection(a));
            w.setBlock(p,a,BOTH);w.setBlock(q,a.setValue(CHEST_TYPE,ChestType.RIGHT),BOTH);
            var left=(ChestBlockEntity)w.getBlockEntity(p);
            var right=(ChestBlockEntity)w.getBlockEntity(q);
            left.setItem(5,new ItemStack(Items.DIAMOND,4));right.setItem(6,new ItemStack(Items.APPLE,8));
            var changed=turn(h,player,p);
            h.assertTrue(changed.getValue(HORIZONTAL_FACING)==SOUTH&&changed.getValue(CHEST_TYPE)==ChestType.RIGHT
                &&w.getBlockState(q).getValue(HORIZONTAL_FACING)==SOUTH&&w.getBlockState(q).getValue(CHEST_TYPE)==ChestType.LEFT,"flip double chest");
            turn(h,player,q);
            h.assertTrue(w.getBlockState(p)==a&&w.getBlockEntity(p)==left&&w.getBlockEntity(q)==right&&left.getItem(5).getCount()==4
                &&right.getItem(6).getCount()==8,"double chest halves and contents");
        }
        h.succeed();
    }
    static void supports(GameTestHelper h){
        var w=h.getLevel();var p=h.absolutePos(new BlockPos(4,2,4));var player=user(h,p);
        for(var face:Direction.values())w.setBlockAndUpdate(p.relative(face),Blocks.STONE.defaultBlockState());
        for(var block:List.of(Blocks.LADDER,Blocks.OAK_WALL_SIGN,Blocks.WALL_BANNER.green(),Blocks.TRIPWIRE_HOOK)){
            w.setBlock(p,block.defaultBlockState().setValue(HORIZONTAL_FACING,EAST),BOTH);
            h.assertTrue(turn(h,player,p).getValue(HORIZONTAL_FACING)==SOUTH,"wall attachment "+block);
        }
        for(var block:List.of(Blocks.LEVER,Blocks.STONE_BUTTON)){
            var surface=block.defaultBlockState().setValue(ATTACH_FACE,AttachFace.WALL).setValue(HORIZONTAL_FACING,SOUTH);
            w.setBlock(p,surface,BOTH);
            var ceiling=turn(h,player,p);
            h.assertTrue(ceiling.getValue(ATTACH_FACE)==AttachFace.CEILING&&ceiling.getValue(HORIZONTAL_FACING).getAxis()==Direction.Axis.Z,"mount on ceiling");
            if(block==Blocks.LEVER)h.assertTrue(turn(h,player,p).getValue(HORIZONTAL_FACING).getAxis()==Direction.Axis.X,"second lever axis");
            var wall=turn(h,player,p);
            h.assertTrue(wall.getValue(ATTACH_FACE)==AttachFace.WALL&&wall.getValue(HORIZONTAL_FACING)==WEST,"wall after ceiling");
        }
        for(var pair:List.of(List.of(Blocks.TORCH,Blocks.WALL_TORCH),List.of(Blocks.SOUL_TORCH,Blocks.SOUL_WALL_TORCH),
                List.of(Blocks.REDSTONE_TORCH,Blocks.REDSTONE_WALL_TORCH),List.of(Blocks.COPPER_TORCH,Blocks.COPPER_WALL_TORCH))){
            var floor=pair.getFirst().defaultBlockState();
            if(floor.hasProperty(LIT))floor=floor.setValue(LIT,false);
            w.setBlock(p,floor,BOTH);
            for(var face:List.of(EAST,SOUTH,WEST,NORTH)){
                var result=turn(h,player,p);
                h.assertTrue(result.is(pair.get(1))&&result.getValue(HORIZONTAL_FACING)==face,"wall torch "+result);
            }
            h.assertTrue(turn(h,player,p)==floor,"torch back on ground with original light");
        }
        w.removeBlock(p,false);
        for(var face:List.of(NORTH,EAST,SOUTH))w.removeBlock(p.relative(face),false);
        var ladder=Blocks.LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,EAST);
        w.setBlockAndUpdate(p,ladder);
        h.assertTrue(click(player,p)==InteractionResult.FAIL&&w.getBlockState(p)==ladder,"no other ladder support");
        w.setBlockAndUpdate(p.north(),Blocks.GLASS.defaultBlockState());
        w.setBlockAndUpdate(p.east(),Blocks.PISTON.defaultBlockState());
        h.assertTrue(click(player,p)==InteractionResult.FAIL&&w.getBlockState(p)==ladder,"ignore glass and piston faces");
        w.setBlockAndUpdate(p.south(),Blocks.STONE.defaultBlockState());
        h.assertTrue(turn(h,player,p).getValue(HORIZONTAL_FACING)==NORTH,"skip unsupported sides");
        w.removeBlock(p,false);
        for(var face:List.of(EAST,NORTH))w.setBlockAndUpdate(p.relative(face),Blocks.JUNGLE_LOG.defaultBlockState());
        w.setBlockAndUpdate(p,Blocks.COCOA.defaultBlockState().setValue(HORIZONTAL_FACING,EAST).setValue(CocoaBlock.AGE,2));
        var pod=turn(h,player,p);
        h.assertTrue(pod.getValue(HORIZONTAL_FACING)==NORTH&&pod.getValue(CocoaBlock.AGE)==2,"only jungle logs, keep cocoa age");
        h.succeed();
    }
}
