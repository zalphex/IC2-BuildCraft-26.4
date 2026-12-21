package industry.buildcraft;

import industry.ic2.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import static industry.buildcraft.BuildCraft.*;

public class StationBlock extends BaseEntityBlock implements WorldlyContainerHolder,Content.Named {
    static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
    static final BooleanProperty LIT=BlockStateProperties.LIT,JOINED=BooleanProperty.create("joined");
    static final IntegerProperty EXCHANGER=IntegerProperty.create("part",0,5),PATTERN=IntegerProperty.create("part",0,9),BLUEPRINT=IntegerProperty.create("part",0,2);
    static final Map<Direction,BooleanProperty> SIDES=PipeBlock.PROPERTY_BY_DIRECTION;
    private static final VoxelShape TANK=Block.box(2,0,2,14,16,14), TABLE=Block.box(0,0,0,16,9,16);
    final String name;
    static Block make(String name,String kind,Properties p){
        if(name.endsWith("_spring"))return new Framework.Spring(name,p);
        if(name.equals("landmark")||name.equals("path_marker"))p.noCollision().strength(.25f,6f);
        if(!Set.of("library","quarry","autoworkbench","mining_well","pump","flood_gate","filtered_buffer","zone_planner","architect_table","filler","builder","replacer").contains(name))p.noOcclusion();
        return switch(name){
            case "tank"->new TankBlock(name,p);
            case "chute"->new ChuteBlock(name,p);
            case "flood_gate"->new FloodBlock(name,p);
            case "heat_exchanger"->new Exchanger(name,p);
            case "filler"->new Filler(name,p);
            case "builder"->new Builder(name,p);
            default->new StationBlock(name,p);
        };
    }
    StationBlock(String name,Properties p){
        super(p);this.name=name;
        var state=stateDefinition.any().setValue(FACING,name.endsWith("_engine")||name.equals("mj_dynamo")?Direction.UP:Direction.NORTH).setValue(LIT,false);
        if(state.hasProperty(JOINED))state=state.setValue(JOINED,false);
        if(state.hasProperty(PATTERN))state=state.setValue(PATTERN,0);
        if(state.hasProperty(BLUEPRINT))state=state.setValue(BLUEPRINT,0);
        if(state.hasProperty(EXCHANGER))state=state.setValue(EXCHANGER,1);
        if(name.equals("chute"))for(var side:SIDES.values())state=state.setValue(side,false);
        if(name.equals("flood_gate"))for(var e:SIDES.entrySet())if(e.getKey()!=Direction.UP)
            state=state.setValue(e.getValue(),true);
        registerDefaultState(state);
    }
    public String machineId(){return name;}
    private static final class ChuteBlock extends StationBlock {
        ChuteBlock(String name,Properties p){super(name,p);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
            super.createBlockStateDefinition(b);
            for(var side:SIDES.values())b.add(side);
        }
    }
    private static final class TankBlock extends StationBlock {
        TankBlock(String n,Properties p){super(n,p);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(JOINED);}
        @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction d,BlockPos other,BlockState neighbor,RandomSource random){
            return d==Direction.DOWN?state.setValue(JOINED,neighbor.is(this)):state;
        }
    }
    private static final class Exchanger extends StationBlock {
        Exchanger(String n,Properties p){super(n,p);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(EXCHANGER);}
    }
    private static final class Filler extends StationBlock {
        Filler(String n,Properties p){super(n,p);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(PATTERN);}
    }
    private static final class Builder extends StationBlock {
        Builder(String n,Properties p){super(n,p);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(BLUEPRINT);}
    }
    private static final class FloodBlock extends StationBlock {
        FloodBlock(String n,Properties p){super(n,p);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
            super.createBlockStateDefinition(b);for(var e:SIDES.entrySet())if(e.getKey()!=Direction.UP)b.add(e.getValue());
        }
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FACING,LIT);}
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState s){return create(pos,s);}
    @Override public WorldlyContainer getContainer(BlockState s,LevelAccessor world,BlockPos pos){
        return world.getBlockEntity(pos) instanceof Station m?m.inventoryEndpoint():null;
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> type){
        if(marker())return null;
        if(level.isClientSide()){
            if(name.endsWith("_engine")||name.equals("mj_dynamo"))return (w,p,s,m)->{if(m instanceof Engine e)e.clientTick();};
            return switch(name){
                case "mining_well","pump" -> (w,p,s,m)->{if(m instanceof Bore b)b.clientTick();};
                case "heat_exchanger" -> (w,p,s,m)->{if(m instanceof industry.buildcraft.Exchanger x)x.clientTick();};
                case "distiller" -> (w,p,s,m)->{if(m instanceof Distiller d)d.clientTick();};
                default -> null;
            };
        }
        return createTickerHelper(type,TYPE.get(),Machine::tick);
    }
    private boolean marker(){return name.equals("landmark")||name.equals("path_marker");}
    @Override protected VoxelShape getBlockSupportShape(BlockState state,BlockGetter world,BlockPos pos){
        if(!name.endsWith("_engine")&&!name.equals("mj_dynamo"))return super.getBlockSupportShape(state,world,pos);
        // The fixed foot opposite the moving piston is the only mounting face.
        // Keep the full collision/selection box used by BlockEngineBase_BC8.
        return switch(state.getValue(FACING)){
            case UP -> Block.box(0,0,0,16,1,16);
            case DOWN -> Block.box(0,15,0,16,16,16);
            case NORTH -> Block.box(0,0,15,16,16,16);
            case SOUTH -> Block.box(0,0,0,16,16,1);
            case EAST -> Block.box(0,0,0,1,16,16);
            case WEST -> Block.box(15,0,0,16,16,16);
        };
    }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext ctx){
        if(name.equals("tank"))return TANK;
        if(name.endsWith("_table")&&!name.equals("architect_table"))return TABLE;
        if(marker())return switch(state.getValue(FACING)){
            case UP -> Block.box(6.4,0,6.4,9.6,10.4,9.6);
            case DOWN -> Block.box(6.4,5.6,6.4,9.6,16,9.6);
            case WEST -> Block.box(5.6,6.4,6.4,16,9.6,9.6);
            case EAST -> Block.box(0,6.4,6.4,10.4,9.6,9.6);
            case SOUTH -> Block.box(6.4,6.4,0,9.6,9.6,10.4);
            case NORTH -> Block.box(6.4,6.4,5.6,9.6,9.6,16);
        };
        return super.getShape(state,world,pos,ctx);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){
        var face=ctx.getHorizontalDirection().getOpposite();
        var state=defaultBlockState();
        if(marker())face=ctx.getClickedFace();
        else if(name.endsWith("_engine")||name.equals("mj_dynamo"))face=Direction.UP;
        else if(name.equals("chute")||name.equals("laser"))face=ctx.getNearestLookingDirection().getOpposite();
        if(name.equals("tank"))state=state.setValue(JOINED,ctx.getLevel().getBlockState(ctx.getClickedPos().below()).is(this));
        return state.setValue(FACING,face);
    }
    @Override protected boolean canSurvive(BlockState s,LevelReader world,BlockPos pos){
        if(!marker())return true;
        var face=s.getValue(FACING);var support=pos.relative(face.getOpposite());
        return world.getBlockState(support).isFaceSturdy(world,support,face);
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,net.minecraft.world.entity.LivingEntity owner,ItemStack item){
        super.setPlacedBy(level,pos,state,owner,item);
        if(!level.isClientSide()&&level.getBlockEntity(pos) instanceof Station block)block.placed(owner,item);
    }
    @Override protected void neighborChanged(BlockState s,Level level,BlockPos pos,Block neighbor,net.minecraft.world.level.redstone.Orientation dir,boolean moved){
        super.neighborChanged(s,level,pos,neighbor,dir,moved);
        if(level.isClientSide())return;
        if(marker()&&!canSurvive(s,level,pos)){level.destroyBlock(pos,true);return;}
        if(level.getBlockEntity(pos) instanceof Station b)b.neighbor(neighbor);
    }
    @Override protected BlockState rotate(BlockState state,Rotation rot){return state.setValue(FACING,rot.rotate(state.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState state,Mirror mirror){return rotate(state,mirror.getRotation(state.getValue(FACING)));}
    @Override protected InteractionResult useItemOn(ItemStack s,BlockState state,Level level,BlockPos pos,Player user,InteractionHand hand,BlockHitResult hit){
        return level.getBlockEntity(pos) instanceof Station m?m.interact(user,hand,hit):InteractionResult.PASS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level level,BlockPos pos,Player user,BlockHitResult hit){
        return level.getBlockEntity(pos) instanceof Station m&&m.open(user,hit)?InteractionResult.SUCCESS:InteractionResult.PASS;
    }
    @Override protected List<ItemStack> getDrops(BlockState s,net.minecraft.world.level.storage.loot.LootParams.Builder loot){
        var out=new ArrayList<>(super.getDrops(s,loot));
        if(loot.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY) instanceof Station m)m.addDrops(out);
        return out;
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState state){return true;}
    @Override protected int getAnalogOutputSignal(BlockState state,Level level,BlockPos pos,Direction side){
        return level.getBlockEntity(pos) instanceof Station m?m.analogSignal():0;
    }
    @Override protected boolean isSignalSource(BlockState state){return true;}
    @Override protected int getSignal(BlockState state,BlockGetter level,BlockPos pos,Direction side){
        return level.getBlockEntity(pos) instanceof Station m?m.redstoneOutput():0;
    }
}
