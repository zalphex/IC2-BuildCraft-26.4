package industry.buildcraft;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.core.Direction.WEST;
import static net.minecraft.core.Direction.NORTH;
import static net.minecraft.core.Direction.DOWN;
import static net.minecraft.core.Direction.UP;
import static net.minecraft.world.InteractionResult.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** BCLib's VanillaRotationHandlers. Interactable blocks retain their normal right click.
 * Sneak to use the wrench on those blocks. Stations and pipes handle their own click. */
final class Wrench extends Gear {
    private static final List<Direction> AXES=List.of(EAST,SOUTH,DOWN,WEST,NORTH,UP);
    private static final List<Direction> TORCH=List.of(EAST,SOUTH,WEST,NORTH,UP);
    private static final List<Direction> HOPPER=List.of(EAST,SOUTH,WEST,NORTH,DOWN);
    private static final List<Direction> HORIZONTAL=List.of(EAST,SOUTH,WEST,NORTH);
    private static final List<Direction> LEVER=List.of(EAST,SOUTH,DOWN,DOWN,WEST,NORTH,UP,UP);
    private static final Block[][] TORCHES={{Blocks.TORCH,Blocks.WALL_TORCH},{Blocks.REDSTONE_TORCH,Blocks.REDSTONE_WALL_TORCH},
        {Blocks.SOUL_TORCH,Blocks.SOUL_WALL_TORCH},{Blocks.COPPER_TORCH,Blocks.COPPER_WALL_TORCH}};

    Wrench(Properties p){super("wrench",p.stacksTo(1));}
    private static boolean allowed(UseOnContext c,BlockPos p){
        var user=c.getPlayer();
        return user!=null&&c.getLevel().isLoaded(p)&&c.getLevel().mayInteract(user,p)
            &&user.mayUseItemAt(p,c.getClickedFace(),c.getItemInHand());
    }
    @Override public InteractionResult useOn(UseOnContext c){
        Level world=c.getLevel();
        var pos=c.getClickedPos();
        if(!allowed(c,pos))return FAIL;
        var state=world.getBlockState(pos);
        var result=rotate(c,world,pos,state);
        if(!world.isClientSide()&&result!=PASS){
            var sounds=state.getSounds(world);
            world.playSound(null,pos,result==SUCCESS?SoundEvents.PISTON_CONTRACT:SoundEvents.PISTON_EXTEND,
                SoundSource.BLOCKS,(sounds.volume()+1)/2,sounds.pitch()*.8f);
            if(result==SUCCESS)Milestones.grant(c.getPlayer(),"wrenched");
        }
        return result;
    }

    private static InteractionResult set(Level world,BlockPos pos,BlockState next){
        return world.isClientSide()||world.setBlockAndUpdate(pos,next)?SUCCESS:FAIL;
    }
    private static Direction next(List<Direction> order,Direction face){
        return order.get((order.indexOf(face)+1)%order.size());
    }
    private static InteractionResult rotate(UseOnContext c,Level w,BlockPos p,BlockState s){
        var b=s.getBlock();
        if(b instanceof DoorBlock)return door(c,w,p,s);
        if(b instanceof ChestBlock&&s.getValue(CHEST_TYPE)!=ChestType.SINGLE)return chest(c,w,p,s);
        if(b instanceof PistonBaseBlock&&s.getValue(EXTENDED))return FAIL;
        if(b instanceof PistonBaseBlock||b instanceof ShulkerBoxBlock||b instanceof DispenserBlock
            ||b instanceof ObserverBlock||b instanceof EndRodBlock)
            return set(w,p,s.setValue(FACING,next(AXES,s.getValue(FACING))));
        if(b instanceof HopperBlock)return set(w,p,s.setValue(FACING_HOPPER,next(HOPPER,s.getValue(FACING_HOPPER))));
        if(b instanceof BannerBlock||b instanceof SkullBlock||b instanceof StandingSignBlock)
            return set(w,p,s.setValue(ROTATION_16,(s.getValue(ROTATION_16)+1)&15));
        if(b instanceof ButtonBlock||b instanceof LeverBlock)return switchFace(w,p,s,b instanceof LeverBlock);
        for(var pair:TORCHES)if(b==pair[0]||b==pair[1])return torch(w,p,s,pair);
        if(b instanceof CocoaBlock||b instanceof TripWireHookBlock||b instanceof LadderBlock
            ||b instanceof WallBannerBlock||b instanceof WallSignBlock){
            var face=s.getValue(HORIZONTAL_FACING);
            for(int i=1;i<HORIZONTAL.size();i++){
                face=face.getClockWise();
                var support=p.relative(b instanceof CocoaBlock?face:face.getOpposite());
                if(!w.isLoaded(support))continue;
                if(b instanceof LadderBlock||b instanceof TripWireHookBlock){
                    var mount=w.getBlockState(support);
                    if(mount.isSignalSource()||excluded(mount.getBlock(),true))continue;
                }
                var candidate=s.setValue(HORIZONTAL_FACING,face);
                if(candidate.canSurvive(w,p))return set(w,p,candidate);
            }
            return FAIL;
        }
        if(b instanceof FenceGateBlock||b instanceof DiodeBlock||b instanceof CarvedPumpkinBlock
            ||b instanceof GlazedTerracottaBlock||b instanceof AnvilBlock||b instanceof EnderChestBlock
            ||b instanceof AbstractFurnaceBlock||b instanceof ChestBlock||b instanceof WallSkullBlock
            ||b instanceof TrapDoorBlock||b instanceof StairBlock){
            var face=s.getValue(HORIZONTAL_FACING);
            var candidate=s.setValue(HORIZONTAL_FACING,face.getClockWise());
            if(face==EAST&&(b instanceof TrapDoorBlock||b instanceof StairBlock))candidate=candidate.cycle(HALF);
            if(!w.isClientSide()&&b instanceof StairBlock)candidate=Block.updateFromNeighbourShapes(candidate,w,p);
            return set(w,p,candidate);
        }
        return PASS;
    }

    // The old isExceptBlockForAttaching and isExceptBlockForAttachWithPiston
    // rules reject several blocks that have a sturdy face in the new game.
    private static boolean excluded(Block support,boolean excludePistons){
        return support instanceof ShulkerBoxBlock||support instanceof LeavesBlock||support instanceof TrapDoorBlock
            ||support instanceof AbstractCauldronBlock||support instanceof StainedGlassBlock
            ||support==Blocks.GLASS||support==Blocks.ICE||support==Blocks.GLOWSTONE||support==Blocks.SEA_LANTERN
            ||support==Blocks.BEACON||excludePistons&&(support instanceof PistonBaseBlock||support==Blocks.PISTON_HEAD);
    }

    // Buttons and levers now encode the mounting surface separately from the facing.
    // Axis Z precedes X for each of the two vertical lever mountings in the original cycle.
    private static InteractionResult switchFace(Level w,BlockPos p,BlockState s,boolean lever){
        var order=lever?LEVER:AXES;
        var facing=s.getValue(HORIZONTAL_FACING);
        Direction old=switch(s.getValue(ATTACH_FACE)){
            case CEILING -> DOWN;
            case FLOOR -> UP;
            case WALL -> facing;
        };
        int start=order.indexOf(old);
        if(lever&&old.getAxis().isVertical()&&facing.getAxis()==Direction.Axis.X)start++;
        for(int i=1;i<order.size();i++){
            int at=(start+i)%order.size();
            var d=order.get(at);
            var support=p.relative(d.getOpposite());
            if(!w.isLoaded(support)||excluded(w.getBlockState(support).getBlock(),d!=UP))continue;
            var surface=d==DOWN?AttachFace.CEILING:d==UP?AttachFace.FLOOR:AttachFace.WALL;
            var turn=d.getAxis().isVertical()?(lever&&order.get(at-1)==d?EAST:NORTH):d;
            var candidate=s.setValue(ATTACH_FACE,surface).setValue(HORIZONTAL_FACING,turn);
            if(candidate.canSurvive(w,p))return set(w,p,candidate);
        }
        return FAIL;
    }
    private static InteractionResult torch(Level w,BlockPos p,BlockState s,Block[] pair){
        var face=s.is(pair[0])?UP:s.getValue(HORIZONTAL_FACING);
        for(int i=1;i<TORCH.size();i++){
            face=next(TORCH,face);
            var support=p.relative(face.getOpposite());
            if(!w.isLoaded(support)||face!=UP&&excluded(w.getBlockState(support).getBlock(),true))continue;
            var candidate=face==UP?pair[0].withPropertiesOf(s):pair[1].withPropertiesOf(s).setValue(HORIZONTAL_FACING,face);
            if(candidate.canSurvive(w,p))return set(w,p,candidate);
        }
        return FAIL;
    }

    private static InteractionResult door(UseOnContext c,Level w,BlockPos p,BlockState s){
        var half=s.getValue(DOUBLE_BLOCK_HALF);
        var q=half==DoubleBlockHalf.LOWER?p.above():p.below();
        if(!allowed(c,q))return FAIL;
        var other=w.getBlockState(q);
        if(!other.is(s.getBlock())||other.getValue(DOUBLE_BLOCK_HALF)==half)return PASS;
        var face=s.getValue(HORIZONTAL_FACING);
        var turn=s.setValue(HORIZONTAL_FACING,face.getClockWise());
        if(face==EAST)turn=turn.cycle(DOOR_HINGE);
        return pair(w,p,s,turn,q,turn.setValue(DOUBLE_BLOCK_HALF,other.getValue(DOUBLE_BLOCK_HALF)));
    }
    private static InteractionResult chest(UseOnContext c,Level w,BlockPos p,BlockState s){
        var face=s.getValue(HORIZONTAL_FACING);
        var side=ChestBlock.getConnectedDirection(s);
        var q=p.relative(side);
        if(!allowed(c,q))return FAIL;
        var other=w.getBlockState(q);
        if(!other.is(s.getBlock())||other.getValue(CHEST_TYPE)==ChestType.SINGLE
            ||other.getValue(HORIZONTAL_FACING)!=face||ChestBlock.getConnectedDirection(other)!=side.getOpposite())return FAIL;
        var turn=s.setValue(HORIZONTAL_FACING,face.getOpposite()).setValue(CHEST_TYPE,other.getValue(CHEST_TYPE));
        var mate=other.setValue(HORIZONTAL_FACING,face.getOpposite()).setValue(CHEST_TYPE,s.getValue(CHEST_TYPE));
        return pair(w,p,s,turn,q,mate);
    }
    /** The chest halves must not see an intermediate mismatched orientation.
     * Keep each block entity at its original position, including contents and name. */
    private static InteractionResult pair(Level w,BlockPos p,BlockState old,BlockState turn,BlockPos q,BlockState mate){
        if(w.isClientSide())return SUCCESS;
        int flags=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE;
        if(!w.setBlock(p,turn,flags))return FAIL;
        if(!w.setBlock(q,mate,flags)){
            w.setBlock(p,old,flags);
            return FAIL;
        }
        for(var pos:List.of(p,q)){
            var state=w.getBlockState(pos);
            w.updateNeighborsAt(pos,state.getBlock(),null);
            state.updateNeighbourShapes(w,pos,Block.UPDATE_ALL);
        }
        return SUCCESS;
    }
}
