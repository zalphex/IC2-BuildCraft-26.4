package industry.ic2;


import net.minecraft.core.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.shapes.*;

public final class Sheet extends Block {
    private static final VoxelShape OUTLINE=Block.box(0,0,0,16,2,16);
    private final boolean sticky,wool;
    Sheet(String id,Properties p){
        super(p.strength(id.equals("resin_sheet")?1.6F:.8F,id.equals("resin_sheet")?.5F:id.equals("rubber_sheet")?2:.8F)
            .noOcclusion().sound(BlockSoundSets.WOOL));
        sticky=id.equals("resin_sheet");wool=id.equals("wool_sheet");
    }
    private static boolean solid(BlockGetter w,BlockPos p){return w.getBlockState(p).isRedstoneConductor(w,p);}
    @Override protected boolean canSurvive(BlockState s,LevelReader w,BlockPos p){
        if(wool||solid(w,p.below()))return true;
        if(!sticky)for(var d:Direction.Plane.HORIZONTAL){
            var adjacent=p.relative(d);
            if(solid(w,adjacent)||w.getBlockState(adjacent).is(this))return true;
        }
        return false;
    }
    @Override protected void neighborChanged(BlockState s,Level w,BlockPos pos,Block b,Orientation d,boolean moved){
        if(!w.isClientSide()&&!canSurvive(s,w,pos))w.destroyBlock(pos,true);
    }
    private boolean anchored(BlockGetter world,BlockPos pos,Direction d){
        for(int i=1;i<=16;i++){
            var p=pos.relative(d,i);
            if(solid(world,p))return true;
            if(!world.getBlockState(p).is(this))break;
            if(solid(world,p.below()))return true;
        }
        return false;
    }
    public boolean supports(BlockGetter w,BlockPos p){
        return solid(w,p.below())||anchored(w,p,Direction.NORTH)&&anchored(w,p,Direction.SOUTH)
            ||anchored(w,p,Direction.EAST)&&anchored(w,p,Direction.WEST);
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext ctx){return OUTLINE;}
    @Override protected VoxelShape getCollisionShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext ctx){
        if(sticky)return Shapes.empty();
        if(ctx instanceof EntityCollisionContext c&&c.getEntity()!=null){
            var e=c.getEntity();
            if(wool&&e instanceof Player&&(e.isShiftKeyDown()||e.getY()<p.getY()+.125-e.maxUpStep()))return Shapes.empty();
            if(!wool&&!solid(w,p.below())&&e.getDeltaMovement().y<=-.4)return Shapes.empty();
        }
        return OUTLINE;
    }
    @Override protected VoxelShape getEntityInsideCollisionShape(BlockState s,BlockGetter w,BlockPos p,Entity e){return Shapes.block();}
    @Override protected void entityInside(BlockState s,Level w,BlockPos p,Entity e,InsideBlockEffectApplier effects,boolean contact){
        var v=e.getDeltaMovement();
        if(sticky){e.fallDistance*=.75;e.setDeltaMovement(v.multiply(.6,.85,.6));return;}
        if(wool){e.fallDistance*=.95;return;}
        if(solid(w,p.below()))return;
        if(e instanceof LivingEntity&&!supports(w,p)){if(!w.isClientSide())w.removeBlock(p,false);return;}
        if(v.y<=-.4){
            boolean jump=e instanceof ServerPlayer player?player.getLastClientInput().jump():e instanceof Player local&&local.isJumping();
            double multiplier=jump?1.3:e instanceof Player&&e.isShiftKeyDown()?.1:.8;
            e.resetFallDistance();e.setDeltaMovement(v.multiply(1.1,-multiplier,1.1));
        }
    }
}
