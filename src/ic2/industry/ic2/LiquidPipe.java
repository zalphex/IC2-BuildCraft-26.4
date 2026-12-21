package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;

/** IC2 Experimental fluid transport. A connection is chosen with a wrench and saved on both ends. */
public final class LiquidPipe extends Machine {
    private static final Direction[] DIRECTIONS=Direction.values();
    private final Direction[] adjacent=new Direction[6],outputs=new Direction[6];
    private static final Map<ServerLevel,Map<BlockPos,String>> spills=new WeakHashMap<>();
    static void register(){
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.LevelTickEvent.Post e)->{
            if(!(e.getLevel() instanceof ServerLevel server))return;
            var queue=spills.remove(server);
            if(queue==null)return;
            queue.forEach((pos,liquid)->{
                if(!server.isLoaded(pos)||!server.isEmptyBlock(pos))return;
                var type=Transport.fluid(liquid);
                if(!type.isEmpty())net.neoforged.neoforge.transfer.fluid.FluidUtil.tryPlaceFluid(type,null,server,pos,true);
            });
        });
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState next){
        if(level instanceof ServerLevel server&&tank(0).amount()>1000)
            spills.computeIfAbsent(server,s->new HashMap<>()).put(pos.immutable(),tank(0).fluid());
        super.preRemoveSideEffects(pos,next);
    }
    private final int rate;
    static int pipeVolume(String id){
        int base=id.startsWith("steel")?4800:2400;
        return id.endsWith("_large")?base*2:id.endsWith("_tiny")?base/6:id.endsWith("_small")?base/3:base;
    }
    static int coverRate(ItemStack s){return s.is(Stacks.ic("pump_mv"))?128:32;}
    LiquidPipe(BlockEntityType<Machine> type,BlockPos pos,BlockState state) {
        super(type,pos,state,6);
        int capacity=pipeVolume(id);
        addTank("pipe",capacity,true,true,f->true);rate=capacity/20;
    }
    public int rate(){return rate;}
    public boolean connected(Direction d){return d!=null&&PipeBlock.connected(getBlockState(),d);}
    @Override public Machine inventoryEndpoint(){return null;}
    @Override public boolean canPlaceItem(int slot,ItemStack s){return slot<6&&(s.is(Stacks.ic("pump_lv"))||s.is(Stacks.ic("pump_mv")));}
    @Override public int slotLimit(int n){return 1;}
    @Override public ResourceHandler<FluidResource> fluidHandler(Direction face){
        return connected(face)?super.fluidHandler(face):null;
    }
    @Override public boolean mayFill(int i,Direction from){return connected(from);}
    @Override public boolean mayDrain(int i,Direction side){return connected(side)&&getItem(side.ordinal()).isEmpty();}
    public void connect(Direction face,boolean state){
        if(level==null||level.isClientSide())return;
        if(connected(face)!=state){
            level.setBlockAndUpdate(worldPosition,PipeBlock.with(getBlockState(),face,state));
            invalidateCapabilities();
        }
        var p=worldPosition.relative(face);
        if(level.isLoaded(p)&&level.getBlockEntity(p) instanceof LiquidPipe other&&other.connected(face.getOpposite())!=state){
            level.setBlockAndUpdate(p,PipeBlock.with(other.getBlockState(),face.getOpposite(),state));
            other.invalidateCapabilities();
        }
    }
    private int send(ServerLevel world,Direction dir,int amount,boolean simulate){
        var t=tank(0);
        if(amount<=0||t.amount()==0)return 0;
        int n=Liquids.insert(world,worldPosition.relative(dir),dir.getOpposite(),t.fluid(),Math.min(t.amount(),amount),simulate);
        if(!simulate)t.drain(n,true);
        return n;
    }
    private int scatter(ServerLevel world,Direction[] sides,int count,int n){
        int moved=0;
        for(int i=0;i<n&&count>0;i++){
            int index=world.getRandom().nextInt(count);
            moved+=send(world,sides[index],1,false);
            sides[index]=sides[--count];
        }
        return moved;
    }
    @Override protected boolean work(ServerLevel server){
        int pulled=0;
        for(var dir:DIRECTIONS){
            var cover=getItem(dir.ordinal());
            if(cover.isEmpty()||!connected(dir)||tank(0).space()==0)continue;
            var target=Transport.fluids(server,worldPosition.relative(dir),dir.getOpposite());
            int max=coverRate(cover);
            pulled+=Transport.moveFluid(target,fluidHandler(dir),f->true,max);
        }
        if(pulled>0)active(server);
        var self=tank(0);
        if(self.amount()<=0)return false;
        int pipes=0,ends=0,volume=self.amount();
        for(var dir:DIRECTIONS) {
            if(!mayDrain(0,dir))continue;
            BlockPos pos=worldPosition.relative(dir);
            if(!server.isLoaded(pos))continue;
            if(server.getBlockEntity(pos) instanceof LiquidPipe other){
                var t=other.tank(0);
                if(other.connected(dir.getOpposite())&&t.accepts(self.fluid())&&t.amount()<=self.amount()){
                    adjacent[pipes++]=dir;volume+=t.amount();
                }
            }else if(send(server,dir,self.amount(),true)>0)outputs[ends++]=dir;
        }
        int average=volume/(pipes+1),extra=volume%(pipes+1);
        for(int i=0;i<pipes;i++){
            var side=adjacent[i];
            if(server.getBlockEntity(worldPosition.relative(side)) instanceof LiquidPipe other)
                send(server,side,average-other.tank(0).amount(),false);
        }
        if(ends==0){
            if(extra>0)scatter(server,adjacent,pipes,extra);
            return false;
        }
        int max=Math.min(average+extra,rate),per=max/ends;
        int moved=0;
        if(per==0)moved=scatter(server,outputs,ends,max);
        else for(int i=0;i<ends;i++)moved+=send(server,outputs[i],per,false);
        if(moved>0)active(server);
        return moved>0;
    }
    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket(){
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }
    @Override public net.minecraft.nbt.CompoundTag getUpdateTag(HolderGetter.Provider registries){return saveCustomOnly(registries);}
    public static final class PipeBlock extends Conduit implements EntityBlock {
        private final Content content;
        PipeBlock(Properties properties,String name,Content content){super(properties,name,null);this.content=content;}
        static boolean connected(BlockState state,Direction face){return state.getValue(PROPERTY_BY_DIRECTION.get(face));}
        static BlockState with(BlockState state,Direction face,boolean v){return state.setValue(PROPERTY_BY_DIRECTION.get(face),v);}
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return content.create(pos,state);}
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState s,BlockEntityType<T> type){
            return level.isClientSide()?null:(w,p,state,t)->{if(t instanceof LiquidPipe pipe)Machine.tick(w,p,state,pipe);};
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){
            var side=ctx.getClickedFace().getOpposite();
            var pos=ctx.getClickedPos().relative(side);var world=ctx.getLevel();
            var state=defaultBlockState();
            for(var d:DIRECTIONS){
                var neighbor=world.getBlockState(ctx.getClickedPos().relative(d));
                if(neighbor.getBlock() instanceof PipeBlock&&connected(neighbor,d.getOpposite()))state=with(state,d,true);
            }
            if(world.getBlockEntity(pos) instanceof LiquidPipe||world.getCapability(Capabilities.Fluid.BLOCK,pos,side.getOpposite())!=null)
                state=with(state,side,true);
            return state;
        }
        @Override protected BlockState updateShape(BlockState state,LevelReader world,ScheduledTickAccess ticks,BlockPos pos,
                Direction dir,BlockPos other,BlockState neighbor,RandomSource random){return state;}
        @Override protected void onPlace(BlockState s,Level level,BlockPos pos,BlockState old,boolean moved){
            if(level.isClientSide()||old.is(this))return;
            for(var dir:DIRECTIONS)if(connected(s,dir)&&level.getBlockEntity(pos.relative(dir)) instanceof LiquidPipe pipe)
                pipe.connect(dir.getOpposite(),true);
        }
        @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level world,BlockPos pos,Player player,
                InteractionHand hand,BlockHitResult hit){
            if(!(world.getBlockEntity(pos) instanceof LiquidPipe pipe))return InteractionResult.PASS;
            var dir=Tools.hitSide(hit);int slot=dir.ordinal();
            if(stack.is(Stacks.ic("wrench_new"))){
                if(world instanceof ServerLevel server){
                    pipe.connect(dir,!pipe.connected(dir));FactorySounds.play(server,pos,"wrench");
                }
            }else if(stack.is(Stacks.ic("crowbar"))){
                if(pipe.getItem(slot).isEmpty())return InteractionResult.PASS;
                if(world instanceof ServerLevel server){
                    popResource(world,pos,pipe.removeItem(slot,1));stack.hurtAndBreak(1,player,hand);
                    FactorySounds.play(server,pos,"crowbar");
                }
            }else if(pipe.canPlaceItem(slot,stack)&&pipe.getItem(slot).isEmpty()){
                if(!world.isClientSide()){pipe.setItem(slot,stack.copyWithCount(1));stack.consume(1,player);}
            }else return InteractionResult.TRY_WITH_EMPTY_HAND;
            if(!world.isClientSide()){
                pipe.setChanged();world.sendBlockUpdated(pos,state,pipe.getBlockState(),2);pipe.invalidateCapabilities();
            }
            return InteractionResult.SUCCESS;
        }
    }
}
