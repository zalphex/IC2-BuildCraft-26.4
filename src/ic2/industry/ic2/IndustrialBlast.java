package industry.ic2;

import it.unimi.dsi.fastutil.longs.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.event.EventHooks;

/** Block ray simulation used by IC2 explosives and reactor failures. Only touches loaded chunks. */
public final class IndustrialBlast {
    public enum Type { NORMAL, HEAT, NUCLEAR }
    private final ServerLevel world;
    private final Vec3 center;
    private final float power,drop;
    private final ServerExplosion event;
    private final Type type;
    private int radiationRange;
    private final Long2DoubleOpenHashMap cache=new Long2DoubleOpenHashMap();
    private final Long2ByteOpenHashMap broken=new Long2ByteOpenHashMap();
    private final List<Hit> targets=new ArrayList<>();
    private final BlockPos.MutableBlockPos scratch=new BlockPos.MutableBlockPos();
    private static final class Hit {
        final Entity entity;final Vec3 direction;final double distance;
        float damage;double velocity;
        Hit(Entity e,Vec3 center){
            entity=e;direction=e.position().subtract(center).normalize();distance=e.position().distanceTo(center);
        }
    }
    private IndustrialBlast(ServerLevel level,BlockPos pos,float power,float drop,Type type){
        this(level,Vec3.atCenterOf(pos),null,power,drop,type);
    }
    private IndustrialBlast(ServerLevel level,Vec3 origin,Entity cause,float power,float drop,Type type){
        this.world=level;this.center=origin;this.type=type;
        this.power=power;this.drop=drop;
        event=new ServerExplosion(level,cause,null,null,center,power,false,Explosion.BlockInteraction.DESTROY);
        cache.defaultReturnValue(Double.NaN);
    }
    public static void explode(ServerLevel level,BlockPos pos,float power,float drop,Type type){
        if(power>0)new IndustrialBlast(level,pos,power,drop,type).run();
    }
    public static void detonate(ServerLevel level,BlockPos pos,float power,float drop,int range){
        detonate(level,Vec3.atCenterOf(pos),null,power,drop,range);
    }
    static void thermal(ServerLevel level,Vec3 origin,Entity owner){
        new IndustrialBlast(level,origin,owner,18F,.95F,Type.HEAT).run();
    }
    static void detonate(ServerLevel level,Vec3 origin,Entity cause,float power,float drop,int range){
        if(power<=0)return;
        var blast=new IndustrialBlast(level,origin,cause,power,drop,range>0?Type.NUCLEAR:Type.NORMAL);
        blast.radiationRange=range;blast.run();
    }
    public static void point(ServerLevel world,Vec3 center,Entity cause,Entity owner){
        var blast=new ServerExplosion(world,cause,null,null,center,1,true,Explosion.BlockInteraction.DESTROY);
        if(EventHooks.onExplosionStart(world,blast))return;
        var blocks=new ArrayList<BlockPos>();var p=BlockPos.containing(center);
        for(var test:BlockPos.betweenClosed(p.offset(-1,-1,-1),p.offset(1,1,1))){
            if(world.isLoaded(test)&&!world.isEmptyBlock(test)&&world.getBlockState(test).getExplosionResistance(world,test,blast)<10)
                blocks.add(test.immutable());
        }
        var entities=new ArrayList<>(world.getEntities(owner,new AABB(center,center).inflate(2)));
        EventHooks.onExplosionDetonate(world,blast,entities,blocks);
        for(var entity:entities)entity.hurtServer(world,blast.getDamageSource(),20);
        for(var test:blocks){
            var state=world.getBlockState(test);
            if(state.canDropFromExplosion(world,test,blast)&&world.getGameRules().get(GameRules.BLOCK_DROPS))
                for(var stack:Block.getDrops(state,world,test,world.getBlockEntity(test),null,ItemStack.EMPTY))Block.popResource(world,test,stack);
            state.onBlockExploded(world,test,blast);
        }
        world.sendParticles(ParticleTypes.EXPLOSION,center.x,center.y,center.z,1,0,0,0,0);
        world.playSound(null,p,SoundEvents.GENERIC_EXPLODE.value(),SoundSource.BLOCKS,1,.95F);
    }
    private void run() {
        if(EventHooks.onExplosionStart(world,event))return;
        double range=power/0.4;
        var entities=new ArrayList<>(world.getEntities((Entity)null,new AABB(center,center).inflate(range),
            e->e instanceof LivingEntity||e instanceof ItemEntity));
        for(var e:entities)targets.add(new Hit(e,center));
        targets.sort(Comparator.comparingDouble(t->t.distance));
        int steps=(int)Math.ceil(Math.PI/Math.atan(1/range));
        for(int p=0;p<steps*2;p++)for(int t=0;t<steps;t++)
            ray(center.x,center.y,center.z,Math.TAU/steps*p,Math.PI/steps*t,power,!targets.isEmpty()&&p%8==0&&t%8==0);
        List<BlockPos> blocks=new ArrayList<>(broken.size());
        for(var iter=broken.keySet().iterator();iter.hasNext();)blocks.add(BlockPos.of(iter.nextLong()));
        EventHooks.onExplosionDetonate(world,event,entities,blocks);
        for(var target:targets)if(entities.contains(target.entity)&&target.damage>0){
            target.entity.hurtServer(world,event.getDamageSource(),target.damage);
            target.entity.push(target.direction.scale(Math.min(60,target.velocity)));
        }
        if(type==Type.NUCLEAR){
            Radiation.cloud(world,center,radiationRange);
            FactorySounds.play(world,BlockPos.containing(center),"nukeexplosion");
        }
        world.sendParticles(ParticleTypes.EXPLOSION_EMITTER,center.x,center.y,center.z,1,0,0,0,0);
        world.playSound(null,BlockPos.containing(center),SoundEvents.GENERIC_EXPLODE.value(),SoundSource.BLOCKS,4,0.7F);
        boolean loot=world.getGameRules().get(GameRules.BLOCK_DROPS);
        Map<Long,List<ItemStack>> byArea=new HashMap<>();
        Map<Long,Integer> peak=new HashMap<>();
        for(var pos:blocks) {
            var state=world.getBlockState(pos);
            if(state.isAir())continue;
            if(loot&&broken.get(pos.asLong())==1&&state.canDropFromExplosion(world,pos,event)) {
                for(var stack:Block.getDrops(state,world,pos,world.getBlockEntity(pos),null,ItemStack.EMPTY)) {
                    if(world.getRandom().nextFloat()>drop)continue;
                    long key=BlockPos.asLong(pos.getX()>>1,0,pos.getZ()>>1);
                    var items=byArea.computeIfAbsent(key,k->new ArrayList<>());
                    peak.merge(key,pos.getY(),Math::max);
                    for(var old:items)if(ItemStack.isSameItemSameComponents(old,stack)){
                        int n=Math.min(stack.getCount(),old.getMaxStackSize()-old.getCount());
                        old.grow(n);stack.shrink(n);if(stack.isEmpty())break;
                    }
                    if(!stack.isEmpty())items.add(stack);
                }
            }
            state.onBlockExploded(world,pos,event);
        }
        byArea.forEach((key,items)->{
            var p=BlockPos.of(key);
            for(var stack:items)Block.popResource(world,new BlockPos(2*p.getX()+world.getRandom().nextInt(2),
                peak.get(key),2*p.getZ()+world.getRandom().nextInt(2)),stack);
        });
    }
    private double absorption(long key){
        double cost=cache.get(key);
        if(!Double.isNaN(cost))return cost;
        if(!world.isInWorldBounds(scratch)||!world.isLoaded(scratch))return -1;
        var s=world.getBlockState(scratch);
        if(s.isAir())cost=0.5;
        else if(s.is(Blocks.WATER)&&type!=Type.NORMAL)cost=1.5;
        else {
            float resistance=s.getExplosionResistance(world,scratch,event);
            if(s.is(Blocks.LAVA)&&!s.getFluidState().isSource())resistance=Math.max(resistance,s.getFluidState().getExplosionResistance());
            cost=resistance<0?-1:0.5+(resistance+4)*0.3*(type==Type.HEAT?6:1);
            if(cost>1000&&!s.is(Blocks.BEDROCK))cost=0.5;
        }
        cache.put(key,cost);return cost;
    }
    private void ray(double x,double y,double z,double phi,double theta,double energy,boolean damage){
        double dx=Math.sin(theta)*Math.cos(phi),dy=Math.cos(theta),dz=Math.sin(theta)*Math.sin(phi);
        for(int step=0;energy>=0.5;step++,x+=dx,y+=dy,z+=dz){
            long key=scratch.set(x,y,z).asLong();
            double cost=absorption(key);
            if(cost<0||cost>energy)break;
            if(cost>0.5)broken.put(key,(byte)(energy>8?3:broken.get(key)|1));
            if(damage&&step%8==4){
                for(var t:targets){
                    if(t.distance<step-5)continue;
                    if(t.distance>=step+5)break;
                    if(t.entity.distanceToSqr(x,y,z)<=25){
                        t.damage+=4*energy;
                        t.velocity+=0.0875*energy;
                    }
                }
            }
            if(cost>10)for(int j=0;j<5;j++)ray(x,y,z,world.getRandom().nextDouble()*Math.TAU,
                    world.getRandom().nextDouble()*Math.PI,cost*0.4,false);
            energy-=cost;
        }
    }
}
