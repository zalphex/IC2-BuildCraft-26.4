package industry.ic2;


import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

public final class Foam extends Block {
    private final boolean reinforced;
    Foam(Properties props,boolean metal){
        super(props.strength(.01F,6).randomTicks().sound(BlockSoundSets.WOOL).noCollision().noOcclusion());
        reinforced=metal;
    }
    private BlockState result(){return Terrain.block(reinforced?"reinforced_stone":"light_gray_wall");}
    static float chance(Level w,BlockPos pos,boolean metal){
        int light=w.getMaxLocalRawBrightness(pos);
        for(var d:Direction.values())light=Math.max(light,w.getMaxLocalRawBrightness(pos.relative(d)));
        return 1F/((metal?600:300)*(16-light)*20);
    }
    @Override protected void randomTick(BlockState s,ServerLevel w,BlockPos p,RandomSource random){
        int speed=w.getGameRules().get(GameRules.RANDOM_TICK_SPEED);
        if(speed>0&&random.nextFloat()<chance(w,p,reinforced)*4096/speed)w.setBlockAndUpdate(p,result());
    }
    @Override protected InteractionResult useItemOn(ItemStack s,BlockState state,Level w,BlockPos pos,Player user,InteractionHand hand,BlockHitResult hit){
        if(!s.is(Items.SAND)&&!s.is(Items.RED_SAND))return InteractionResult.TRY_WITH_EMPTY_HAND;
        if(!w.isClientSide()&&w.setBlockAndUpdate(pos,result()))s.consume(1,user);
        return InteractionResult.SUCCESS;
    }

    /** Hidden cable identity and exterior colour are independent. Only the printed variant carries surface data. */
    public static class Covered extends Block implements StateHardness {
        static final int SOFT=16;
        static final IntegerProperty SKIN=IntegerProperty.create("finish",0,SOFT);
        static final IntegerProperty CORE=IntegerProperty.create("core",0,Conduit.names().size()-1);
        static final BooleanProperty POWER=BlockStateProperties.POWERED;
        static final List<String> IDs=List.copyOf(Conduit.names());
        Covered(Properties p){
            super(p.noOcclusion().strength(3F,18F).sound(BlockSoundSets.STONE).noLootTable());
            registerDefaultState(stateDefinition.any().setValue(SKIN,SOFT).setValue(Conduit.COLOR,DyeColor.BLACK).setValue(POWER,false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(SKIN,CORE,Conduit.COLOR,POWER);}
        static String name(BlockState s){return IDs.get(s.getValue(CORE));}
        public static BlockState wire(BlockState s){
            if(!(s.getBlock() instanceof Covered))return s;
            var inner=Terrain.block(name(s));
            if(inner.hasProperty(Conduit.COLOR))inner=inner.setValue(Conduit.COLOR,s.getValue(Conduit.COLOR));
            if(inner.hasProperty(POWER))inner=inner.setValue(POWER,s.getValue(POWER));
            return inner;
        }
        public static boolean apply(ServerLevel world,BlockPos pos){
            var s=world.getBlockState(pos);
            if(!(s.getBlock() instanceof Conduit b)||!b.cable)return false;
            return world.setBlockAndUpdate(pos,Terrain.block("covered_cable").setValue(CORE,IDs.indexOf(b.id))
                .setValue(Conduit.COLOR,Conduit.color(s)).setValue(POWER,s.getValueOrElse(POWER,false)));
        }
        @Override protected boolean isSignalSource(BlockState s){return name(s).equals("detector_cable");}
        @Override protected int getSignal(BlockState s,BlockGetter w,BlockPos pos,Direction d){return isSignalSource(s)&&s.getValue(POWER)?15:0;}
        @Override protected boolean hasAnalogOutputSignal(BlockState s){return isSignalSource(s);}
        @Override protected int getAnalogOutputSignal(BlockState s,Level w,BlockPos pos,Direction face){
            return w instanceof ServerLevel server?Math.clamp((long)EnergyGrid.transmitted(server,pos)*15/8192,0,15):0;
        }
        private void splitter(BlockState s,Level world,BlockPos p){
            if(!world.isClientSide()&&name(s).equals("splitter_cable")&&s.getValue(POWER)!=world.hasNeighborSignal(p)){
                world.setBlock(p,s.cycle(POWER),Block.UPDATE_CLIENTS);EnergyGrid.invalidate(world,p);
            }
        }
        @Override protected void neighborChanged(BlockState s,Level w,BlockPos pos,Block b,Orientation d,boolean moved){splitter(s,w,pos);}
        @Override protected void onPlace(BlockState s,Level w,BlockPos pos,BlockState old,boolean moved){
            if(!w.isClientSide()){
                EnergyGrid.invalidate(w,pos);splitter(s,w,pos);
                if(s.getValue(SKIN)==SOFT||isSignalSource(s)&&s.getValue(POWER))w.scheduleTick(pos,this,1);
            }
        }
        @Override protected void affectNeighborsAfterRemoval(BlockState state,ServerLevel level,BlockPos pos,boolean moved){EnergyGrid.invalidate(level,pos);}
        @Override protected void tick(BlockState state,ServerLevel server,BlockPos pos,RandomSource rng){
            var next=state;
            if(state.getValue(SKIN)==SOFT&&rng.nextFloat()<chance(server,pos,false))next=next.setValue(SKIN,DyeColor.LIGHT_GRAY.getId());
            if(isSignalSource(state)&&state.getValue(POWER)&&EnergyGrid.transmitted(server,pos)==0)next=next.setValue(POWER,false);
            if(next!=state)server.setBlockAndUpdate(pos,next);
            if(next.getValue(SKIN)==SOFT)server.scheduleTick(pos,this,1);
            else if(isSignalSource(next)&&next.getValue(POWER))server.scheduleTick(pos,this,32);
        }
        static void detect(ServerLevel world,BlockPos pos,BlockState s){
            if(!s.getValue(POWER)){world.setBlockAndUpdate(pos,s.setValue(POWER,true));world.scheduleTick(pos,s.getBlock(),32);}
        }
        @Override protected ItemStack getCloneItemStack(LevelReader level,BlockPos p,BlockState s,boolean data){return new ItemStack(Stacks.ic(name(s)));}
        @Override protected void attack(BlockState state,Level level,BlockPos p,Player user){Conduit.strip(level,p,user);}
        @Override protected VoxelShape getCollisionShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext ctx){
            if(s.getValue(SKIN)!=SOFT)return Shapes.block();
            var cable=wire(s);return cable.getCollisionShape(w,p,ctx);
        }
        @Override public float hardness(BlockState s){return s.getValue(SKIN)==SOFT?.01F:3;}
        @Override public float getExplosionResistance(BlockState s,BlockGetter world,BlockPos pos,Explosion explosion){
            return s.getValue(SKIN)==SOFT?.5F:18;
        }
        @Override public boolean onDestroyedByPlayer(BlockState state,Level w,BlockPos p,Player user,ItemStack tool,boolean harvest,net.minecraft.world.level.material.FluidState fluid){
            var raw=wire(state);
            w.setBlockAndUpdate(p,((Conduit)raw.getBlock()).connections(raw,w,p));return false;
        }
        @Override protected InteractionResult useItemOn(ItemStack s,BlockState state,Level w,BlockPos pos,Player user,InteractionHand hand,BlockHitResult hit){
            if(state.getValue(SKIN)==SOFT&&(s.is(Items.SAND)||s.is(Items.RED_SAND))){
                if(!w.isClientSide()&&w.setBlockAndUpdate(pos,state.setValue(SKIN,DyeColor.LIGHT_GRAY.getId())))s.consume(1,user);
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
    }
}
