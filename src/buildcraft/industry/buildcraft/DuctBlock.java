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

public final class DuctBlock extends PipeBlock implements Content.Named,EntityBlock {
    final String name;
    DuctBlock(String name,Properties p){
        super(8,p);this.name=name;
        var state=stateDefinition.any();
        for(var prop:PROPERTY_BY_DIRECTION.values())state=state.setValue(prop,false);
        registerDefaultState(state);
    }
    public String machineId(){return name;}
    @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx){
        return Settings.enabled(name)?super.getStateForPlacement(ctx):null;
    }
    public static BooleanProperty arm(Direction side){return PROPERTY_BY_DIRECTION.get(side);}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(NORTH,EAST,SOUTH,WEST,UP,DOWN);}
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState s){return BuildCraft.create(pos,s);}
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState s,BlockEntityType<T> type){
        return level.isClientSide()?null:(w,p,state,t)->{if(t instanceof Duct pipe)Machine.tick(w,p,state,pipe);};
    }
    @Override protected void neighborChanged(BlockState s,Level level,BlockPos pos,Block neighbor,net.minecraft.world.level.redstone.Orientation dir,boolean moved){
        super.neighborChanged(s,level,pos,neighbor,dir,moved);
        if(!level.isClientSide()&&level.getBlockEntity(pos) instanceof Duct pipe)pipe.neighbor(neighbor);
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,net.minecraft.world.entity.LivingEntity owner,ItemStack item){
        if(!level.isClientSide()&&level.getBlockEntity(pos) instanceof Duct pipe)pipe.placed(owner,item);
    }
    @Override protected InteractionResult useItemOn(ItemStack s,BlockState state,Level level,BlockPos pos,Player user,InteractionHand hand,BlockHitResult hit){
        return level.getBlockEntity(pos) instanceof Duct pipe?pipe.interact(user,hand,hit):InteractionResult.PASS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level level,BlockPos pos,Player user,BlockHitResult hit){
        return level.getBlockEntity(pos) instanceof Duct pipe&&pipe.open(user,hit)?InteractionResult.SUCCESS:InteractionResult.PASS;
    }
    @Override protected ItemStack getCloneItemStack(LevelReader world,BlockPos pos,BlockState s,boolean includeData){
        return world.getBlockEntity(pos) instanceof Duct d?d.product():stack(name);
    }
    @Override protected List<ItemStack> getDrops(BlockState s,net.minecraft.world.level.storage.loot.LootParams.Builder loot){
        var out=new ArrayList<>(super.getDrops(s,loot));
        if(loot.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY) instanceof Duct d){
            for(var item:out)if(item.is(asItem()))Brush.color(item,d.color());
            d.addDrops(out);
        }
        return out;
    }
    @Override protected VoxelShape getEntityInsideCollisionShape(BlockState s,BlockGetter w,BlockPos p,net.minecraft.world.entity.Entity e){
        return name.equals("obsidian_transport_pipe")?Shapes.block():super.getEntityInsideCollisionShape(s,w,p,e);
    }
    @Override protected void entityInside(BlockState s,Level level,BlockPos p,net.minecraft.world.entity.Entity e,net.minecraft.world.entity.InsideBlockEffectApplier effects,boolean contact){
        if(level instanceof ServerLevel&&name.equals("obsidian_transport_pipe")&&level.getBlockEntity(p) instanceof Obsidian pipe)pipe.touch(e);
    }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter world,BlockPos p,CollisionContext ctx){
        VoxelShape base=super.getShape(state,world,p,ctx);
        if(world.getBlockEntity(p) instanceof Duct d&&d.mounted()!=null)return d.mounted().shape(base);
        return base;
    }
    @Override public boolean onDestroyedByPlayer(BlockState state,Level level,BlockPos pos,Player user,ItemStack tool,boolean harvest,net.minecraft.world.level.material.FluidState fluid){
        if(level.getBlockEntity(pos) instanceof Duct pipe&&pipe.mounted()!=null
            &&user.pick(user.blockInteractionRange(),1,false) instanceof BlockHitResult hit&&hit.getBlockPos().equals(pos)
            &&pipe.mounted().remove(user,hit))return false;
        return super.onDestroyedByPlayer(state,level,pos,user,tool,harvest,fluid);
    }
    @Override public ItemStack getCloneItemStack(LevelReader world,BlockPos p,BlockState s,boolean includeData,Player user){
        if(user!=null&&world.getBlockEntity(p) instanceof Duct pipe&&pipe.mounted()!=null
            &&user.pick(user.blockInteractionRange(),1,false) instanceof BlockHitResult hit&&hit.getBlockPos().equals(p)){
            var stack=pipe.mounted().pick(hit);
            if(!stack.isEmpty())return stack;
        }
        return getCloneItemStack(world,p,s,includeData);
    }
    @Override protected int getDirectSignal(BlockState s,BlockGetter world,BlockPos p,Direction d){return getSignal(s,world,p,d);}
    @Override protected boolean isSignalSource(BlockState s){return true;}
    @Override protected int getSignal(BlockState s,BlockGetter world,BlockPos p,Direction d){
        return world.getBlockEntity(p) instanceof Duct pipe?pipe.outputSignal(d.getOpposite()):0;
    }
}
