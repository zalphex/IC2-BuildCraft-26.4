package industry.ic2;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;

/** The registered IC2 particle is separate from the mining laser. The supplied
 * production build does not put its prototype launcher in the item registry. */
public final class HeatParticle extends Projectile {
    private int life=6000;
    private double core,reach;
    private Vec3 axis;
    private Vec3[] spokes;
    public HeatParticle(EntityType<? extends HeatParticle> type,Level world){
        super(type,world);noPhysics=true;
    }
    public static HeatParticle from(LivingEntity source){
        var entity=new HeatParticle(Explosives.PARTICLE.get(),source.level());
        entity.setOwner(source);entity.setPos(source.getEyePosition());
        entity.setDeltaMovement(source.getLookAngle().scale(8));
        entity.core=1;entity.reach=2;
        return entity;
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder data){}
    @Override protected void addAdditionalSaveData(ValueOutput out){
        super.addAdditionalSaveData(out);
        out.putInt("Life",life);out.putDouble("CoreRadius",core);out.putDouble("InfluenceRadius",reach);
    }
    @Override protected void readAdditionalSaveData(ValueInput in){
        super.readAdditionalSaveData(in);
        life=Math.clamp(in.getIntOr("Life",6000),0,6000);
        core=Math.clamp(in.getDoubleOr("CoreRadius",0),0,1);
        reach=Math.clamp(in.getDoubleOr("InfluenceRadius",0),core,2);
        axis=null;spokes=null;
    }
    private void directions(Vec3 direction){
        if(spokes!=null&&direction.distanceToSqr(axis)<1e-12)return;
        axis=direction;
        var basis=direction.cross(Math.abs(direction.y)>.99999?Vec3.X_AXIS:Vec3.Y_AXIS).normalize().scale(reach);
        var normal=direction.cross(basis);
        double angle=2*Math.atan(.5/reach);
        spokes=new Vec3[(int)Math.ceil(Math.TAU/angle)];
        for(int i=0;i<spokes.length;i++)spokes[i]=basis.scale(Math.cos(angle*i)).add(normal.scale(Math.sin(angle*i)));
    }
    private BlockHitResult trace(ServerLevel w,Vec3 at,Vec3 end){
        return w.clip(new ClipContext(at,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.SOURCE_ONLY,this));
    }
    @Override public void tick(){
        super.tick();
        var motion=getDeltaMovement();var at=position();var next=at.add(motion);
        if(!(level() instanceof ServerLevel w)){setPos(next);return;}
        if(life--<=0||!Double.isFinite(motion.lengthSqr())||motion.lengthSqr()>256||
            !w.getWorldBorder().isWithinBounds(BlockPos.containing(next))||!w.isLoaded(BlockPos.containing(next))){
            discard();return;
        }
        if(motion.lengthSqr()<1e-12)return;
        var block=trace(w,at,next);
        var end=block.getType()==HitResult.Type.MISS?next:block.getLocation();
        HitResult hit=block;
        var owner=getOwner();
        double nearest=at.distanceToSqr(end);
        for(var target:w.getEntities(this,new AABB(at,end).inflate(reach))){
            if(target==owner||!target.canBeHitByProjectile())continue;
            var point=target.getBoundingBox().inflate(core).clip(at,end);
            if(point.isPresent()&&at.distanceToSqr(point.get())<nearest){
                nearest=at.distanceToSqr(point.get());hit=new EntityHitResult(target,point.get());
            }
        }
        if(reach>0&&nearest>1e-12){
            directions(motion.normalize());
            var processed=new HashSet<BlockPos>();
            double length=at.distanceTo(end);
            for(int i=0;i<length;i++){
                var origin=at.add(axis.scale(i));
                for(var spoke:spokes){
                    var test=origin.add(spoke);
                    if(!w.isLoaded(BlockPos.containing(test)))continue;
                    var contact=trace(w,origin,test);
                    if(contact.getType()==HitResult.Type.BLOCK&&processed.add(contact.getBlockPos()))influence(w,contact);
                }
            }
        }
        if(hit.getType()==HitResult.Type.MISS){setPos(next);return;}
        setPos(hit.getLocation());
        if(!NeoForge.EVENT_BUS.post(new ProjectileImpactEvent(this,hit)).isCanceled())IndustrialBlast.thermal(w,position(),owner);
        discard();
    }
    private void influence(ServerLevel level,BlockHitResult hit){
        var pos=hit.getBlockPos();var state=level.getBlockState(pos);
        if(state.isAir()||state.hasBlockEntity()||!Mining.permitted(level,pos,state))return;
        if(state.is(Blocks.WATER)){level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());return;}
        var drops=Mining.drops(level,pos,state,ItemStack.EMPTY);
        if(drops.size()!=1||drops.getFirst().getCount()!=1)return;
        var input=new SingleRecipeInput(drops.getFirst());
        var cooked=level.recipeAccess().getRecipeFor(RecipeType.SMELTING,input,level)
            .map(r->r.value().assemble(input)).orElse(ItemStack.EMPTY);
        if(cooked.getItem() instanceof BlockItem product){
            level.setBlockAndUpdate(pos,product.getBlock().defaultBlockState());
        }else if(state.isFlammable(level,pos,hit.getDirection())){
            var beyond=pos.relative(hit.getDirection().getOpposite());
            if(level.isLoaded(beyond)&&level.isEmptyBlock(beyond)&&Mining.permitted(level,beyond,level.getBlockState(beyond)))
                level.setBlockAndUpdate(beyond,BaseFireBlock.getState(level,beyond));
        }
    }
}
