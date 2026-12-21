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

final class Framework {
    static final class Frame extends PipeBlock {
        Frame(Properties p){
            super(8,p);
            var s=stateDefinition.any();
            for(var k:PROPERTY_BY_DIRECTION.values())s=s.setValue(k,false);
            registerDefaultState(s);
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(NORTH,EAST,SOUTH,WEST,UP,DOWN);}
        private boolean connect(BlockState s){return s.is(this)||s.getBlock() instanceof StationBlock b&&b.name.equals("quarry");}
        BlockState construct(LevelReader level,BlockPos pos){
            var s=defaultBlockState();
            for(var d:Direction.values())s=s.setValue(PROPERTY_BY_DIRECTION.get(d),connect(level.getBlockState(pos.relative(d))));
            return s;
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){return construct(ctx.getLevel(),ctx.getClickedPos());}
        @Override protected BlockState updateShape(BlockState s,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction d,BlockPos other,BlockState neighbor,RandomSource random){
            return s.setValue(PROPERTY_BY_DIRECTION.get(d),connect(neighbor));
        }
    }
    static final class Tube extends Block {
        Tube(Properties p){super(p);}
        @Override protected RenderShape getRenderShape(BlockState s){return RenderShape.INVISIBLE;}
        @Override protected VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext ctx){return Block.box(4,0,4,12,16,12);}
        @Override public boolean onDestroyedByPlayer(BlockState state,Level world,BlockPos pos,Player user,ItemStack tool,boolean harvest,net.minecraft.world.level.material.FluidState fluid){
            var p=pos.above();
            while(world.getBlockState(p).is(this))p=p.above();
            if(world.getBlockState(p).is(block("mining_well")))return false;
            return super.onDestroyedByPlayer(state,world,pos,user,tool,harvest,fluid);
        }
    }
    static final class Spring extends StationBlock {
        final boolean oil;
        Spring(String name,Properties p){super(name,p.noLootTable().strength(-1,3600000).sound(net.minecraft.world.level.block.sounds.BlockSoundSets.STONE).randomTicks());oil=name.equals("oil_spring");}
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> type){return null;}
        @Override protected void onPlace(BlockState s,Level level,BlockPos pos,BlockState old,boolean moved){
            if(!old.is(this)&&!level.isClientSide())level.scheduleTick(pos,this,oil?6000:5);
        }
        @Override protected void randomTick(BlockState s,ServerLevel world,BlockPos p,RandomSource r){tick(s,world,p,r);}
        @Override protected void tick(BlockState s,ServerLevel world,BlockPos p,RandomSource r){
            world.scheduleTick(p,this,oil?6000:5);
            if(world.isEmptyBlock(p.above())&&(!oil||r.nextInt(8)==0))
                world.setBlockAndUpdate(p.above(),(oil?block("oil"):Blocks.WATER).defaultBlockState());
        }
    }
}
