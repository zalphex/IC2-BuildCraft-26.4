package industry.ic2;

import com.mojang.serialization.MapCodec;
import java.util.Locale;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.EnumProperty;

public final class RubberWood extends Block {
    public enum Resin implements StringRepresentable {
        PLAIN_Y, PLAIN_X, PLAIN_Z, DRY_NORTH, DRY_SOUTH, DRY_WEST, DRY_EAST, WET_NORTH, WET_SOUTH, WET_WEST, WET_EAST;
        public String getSerializedName(){return name().toLowerCase(Locale.ROOT);}
        public boolean wet(){return ordinal()>=7;}
        public boolean dry(){return ordinal()>=3 && !wet();}
        public Direction direction(){return ordinal()<3?null:Direction.valueOf(name().substring(4));}
        public static Resin hole(Direction side,boolean wet){return valueOf((wet?"WET_":"DRY_")+side.name());}
    }
    public static final EnumProperty<Resin> RESIN=EnumProperty.create("resin",Resin.class);
    RubberWood(Properties p) {
        super(p.randomTicks());
        registerDefaultState(stateDefinition.any().setValue(RESIN,Resin.PLAIN_Y));
    }
    protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(RESIN);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){
        return defaultBlockState().setValue(RESIN,switch(ctx.getClickedFace().getAxis()){
            case X->Resin.PLAIN_X;case Z->Resin.PLAIN_Z;default->Resin.PLAIN_Y;
        });
    }
    @Override protected BlockState rotate(BlockState state,Rotation rotation) {
        Resin type=state.getValue(RESIN);
        if(type.direction()!=null)return state.setValue(RESIN,Resin.hole(rotation.rotate(type.direction()),type.wet()));
        if(type==Resin.PLAIN_Y||rotation==Rotation.NONE||rotation==Rotation.CLOCKWISE_180)return state;
        return state.setValue(RESIN,type==Resin.PLAIN_X?Resin.PLAIN_Z:Resin.PLAIN_X);
    }
    @Override protected BlockState mirror(BlockState state,Mirror mirror) {
        Resin type=state.getValue(RESIN);
        return type.direction()==null?state:rotate(state,mirror.getRotation(type.direction()));
    }
    @Override public PushReaction getPistonPushReaction(BlockState state){
        return state.getValue(RESIN).direction()==null?PushReaction.PUSH_PULL:PushReaction.IMMOVEABLE;
    }
    /** Ic2Leaves uses the old four-block leaf support radius. The 26.4 distance
     * propagation also traverses neighboring species and respects placed leaves. */
    static final class Crown extends TintedParticleLeavesBlock {
        Crown(Properties p){super(.01f,p.strength(.2f).randomTicks().noOcclusion().sound(BlockSoundSets.GRASS).ignitedByLava());}
        @Override protected boolean decaying(BlockState state){
            return !state.getValue(PERSISTENT)&&state.getValue(DISTANCE)>4;
        }
        @Override protected boolean isRandomlyTicking(BlockState state){return decaying(state);}
    }
    static final class Sapling extends SaplingBlock {
        Sapling(Properties p){
            super(Terrain.grower(),p.noCollision().randomTicks().instabreak().sound(BlockSoundSets.GRASS).pushReaction(PushReaction.POPPED));
        }
        @Override protected void randomTick(BlockState state,ServerLevel world,BlockPos pos,RandomSource rng){
            if(!world.isAreaLoaded(pos,2))return;
            if(!state.canSurvive(world,pos)){world.destroyBlock(pos,true);return;}
            if(world.getMaxLocalRawBrightness(pos.above())>=9&&rng.nextInt(30)==0)advanceTree(world,pos,state,rng);
        }
        @Override public boolean isValidBonemealTarget(LevelReader w,BlockPos p,BlockState s,BonemealSource src){return true;}
        @Override public boolean isBonemealSuccess(Level w,RandomSource r,BlockPos p,BlockState s,BonemealSource src){return true;}
        @Override public void advanceTree(ServerLevel w,BlockPos p,BlockState s,RandomSource r){
            if(w.isAreaLoaded(p,2))treeGrower.growTree(w,w.getChunkSource().getGenerator(),p,s,r);
        }
    }
    @Override protected void randomTick(BlockState state,ServerLevel world,BlockPos pos,RandomSource random) {
        Resin type=state.getValue(RESIN);
        if(type.dry() && random.nextInt(7)==0)world.setBlockAndUpdate(pos,state.setValue(RESIN,Resin.hole(type.direction(),true)));
    }
    @Override protected void spawnAfterBreak(BlockState state,ServerLevel level,BlockPos pos,ItemStack tool,boolean xp,Entity entity) {
        super.spawnAfterBreak(state,level,pos,tool,xp,entity);
        if(state.getValue(RESIN).direction()!=null && level.getRandom().nextInt(6)==0)popResource(level,pos,new ItemStack(Stacks.ic("resin")));
    }
    public static boolean tap(ServerLevel level,BlockPos pos,Direction side) {
        BlockState s=level.getBlockState(pos);
        if(!(s.getBlock() instanceof RubberWood))return false;
        Resin type=s.getValue(RESIN);
        if(type.direction()!=side)return false;
        int n;
        if(type.wet()) {
            level.setBlockAndUpdate(pos,s.setValue(RESIN,Resin.hole(side,false)));
            n=level.getRandom().nextInt(3)+1;
        } else {
            if(level.getRandom().nextInt(5)==0)level.setBlockAndUpdate(pos,s.setValue(RESIN,Resin.PLAIN_Y));
            if(level.getRandom().nextInt(5)!=0)return false;
            n=2; // The supplied build calls ejectResin twice when tapping a dry spot by hand.
        }
        for(int i=0;i<n;i++){
            var item=new net.minecraft.world.entity.item.ItemEntity(level,pos.getX()+.5+side.getStepX()*.3,
                pos.getY()+.5,pos.getZ()+.5+side.getStepZ()*.3,new ItemStack(Stacks.ic("resin")));
            item.setDefaultPickUpDelay();
            level.addFreshEntity(item);
        }
        FactorySounds.play(level,pos,"treetap");
        return true;
    }
}
