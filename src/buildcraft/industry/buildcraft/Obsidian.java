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


import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.transaction.*;

public final class Obsidian extends ItemDuct {
    private int pause;
    private final Map<ItemEntity,Long> ignored=new WeakHashMap<>();
    Obsidian(BlockPos p,BlockState s){super(p,s);}
    @Override public boolean drawsPower(){return true;}
    @Override protected void loadAdditional(ValueInput in){super.loadAdditional(in);pause=20;}
    @Override protected void recordDrop(ItemEntity item){ignored.put(item,level.getGameTime()+20);}
    @Override protected boolean flow(ServerLevel w){if(pause>0)pause--;return super.flow(w);}
    private static ItemStack take(Entity entity,Direction face,int limit,boolean simulate){
        if(entity instanceof ItemEntity item){
            ItemStack left=item.getItem().copy();ItemStack taken=left.split(limit);
            if(!simulate){if(left.isEmpty())item.discard();else item.setItem(left);}
            return taken;
        }
        if(entity instanceof AbstractArrow arrow&&arrow.pickup==AbstractArrow.Pickup.ALLOWED){
            var stack=arrow.getPickupItemStackOrigin().copy();
            if(!stack.isEmpty()&&!simulate)entity.discard();
            return stack;
        }
        var storage=entity.getCapability(Capabilities.Item.ENTITY_AUTOMATION,face);
        if(storage!=null)for(int i=0;i<storage.size();i++){
            var r=storage.getResource(i);if(r.isEmpty())continue;
            try(var tx=Transaction.open(null)){
                int n=storage.extract(i,r,Math.min(limit,r.toStack().getMaxStackSize()),tx);
                if(n>0){if(!simulate)tx.commit();return r.toStack(n);}
            }
        }
        return ItemStack.EMPTY;
    }
    private long collect(Entity e,Direction open,long available,boolean simulate){
        if(!e.isAlive()||e instanceof LivingEntity)return 0;
        if(e instanceof ItemEntity item&&ignored.getOrDefault(item,0L)>level.getGameTime())return 0;
        long cost=available==Long.MAX_VALUE?0:(long)(Math.max(1,Math.sqrt(e.distanceToSqr(Vec3.atCenterOf(worldPosition))))*(MJ/4)+MJ/2);
        int limit=cost==0?Integer.MAX_VALUE:Math.clamp(available/cost,0,Integer.MAX_VALUE);
        if(limit==0)return 0;
        var stack=take(e,open.getOpposite(),limit,simulate);
        if(stack.isEmpty())return 0;
        if(!simulate){force(stack,open,.04);active((ServerLevel)level);}
        return stack.getCount()*cost;
    }
    public void touch(Entity e){
        var d=soleOpening();
        if(d!=null&&level instanceof ServerLevel)collect(e,d,Long.MAX_VALUE,false);
    }
    private record Catch(Entity entity,ItemStack stack,Direction open){}
    private final class Captures extends SnapshotJournal<Integer>{
        private final ArrayList<Catch> queue=new ArrayList<>(1);
        int reserved(Entity entity){
            int n=0;
            for(var c:queue)if(c.entity==entity)n+=c.stack.getCount();
            return n;
        }
        void stage(TransactionContext tx,Entity entity,ItemStack stack,Direction open){
            updateSnapshots(tx);queue.add(new Catch(entity,stack,open));
        }
        @Override protected Integer createSnapshot(){return queue.size();}
        @Override protected void revertToSnapshot(Integer n){queue.subList(n,queue.size()).clear();}
        @Override protected void onRootCommit(Integer n){
            for(var c:queue){
                if(c.entity==null)force(c.stack,c.open,.04);
                else if(c.entity.isAlive()){
                    var taken=take(c.entity,c.open.getOpposite(),c.stack.getCount(),false);
                    if(!taken.isEmpty())force(taken,c.open,.04);
                }
            }
            queue.clear();if(level instanceof ServerLevel w)active(w);
        }
    }
    private Captures captures;
    @Override int paidExtraction(int rf,long quantum,TransactionContext parent){
        if(!(level instanceof ServerLevel w)||pause>0||rf<=0)return 0;
        var d=soleOpening();if(d==null)return 0;
        var center=Vec3.atCenterOf(worldPosition);var axis=d.getAxis();
        for(int i=1;i<=4;i++){
            var test=center.relative(d,i);
            var box=AABB.ofSize(test,.8,.8,.8).inflate(axis==Direction.Axis.X?.5:i,axis==Direction.Axis.Y?.5:i,axis==Direction.Axis.Z?.5:i);
            for(var entity:w.getEntities((Entity)null,box,e->!(e instanceof LivingEntity)&&e.isAlive())){
                if(entity instanceof ItemEntity item&&ignored.getOrDefault(item,0L)>w.getGameTime())continue;
                long cost=(long)(Math.max(1,Math.sqrt(entity.distanceToSqr(center)))*(MJ/4)+MJ/2);
                int max=Math.clamp(rf*quantum/cost,0,Integer.MAX_VALUE);
                if(max==0)continue;
                if(captures==null)captures=new Captures();
                if(entity instanceof ItemEntity||entity instanceof AbstractArrow){
                    var sample=take(entity,d.getOpposite(),Integer.MAX_VALUE,true);
                    int n=Math.min(max,sample.getCount()-captures.reserved(entity));
                    while(n>0&&n*cost%quantum!=0)n--;
                    if(n<=0)continue;
                    captures.stage(parent,entity,sample.copyWithCount(n),d);
                    return (int)(n*cost/quantum);
                }
                var storage=entity.getCapability(Capabilities.Item.ENTITY_AUTOMATION,d.getOpposite());
                if(storage!=null)for(int slot=0;slot<storage.size();slot++){
                    var resource=storage.getResource(slot);if(resource.isEmpty())continue;
                    int count=Math.min(max,Math.min(storage.getAmountAsInt(slot),resource.toStack().getMaxStackSize()));
                    while(count>0&&count*cost%quantum!=0)count--;
                    if(count<=0)continue;
                    try(var tx=Transaction.open(parent)){
                        if(storage.extract(slot,resource,count,tx)==count){
                            captures.stage(tx,null,resource.toStack(count),d);
                            tx.commit();return (int)(count*cost/quantum);
                        }
                    }
                }
            }
        }
        return Math.min(rf,(int)(MJ/quantum));
    }
    @Override public long accept(long offered,boolean simulate){
        if(!(level instanceof ServerLevel w)||pause>0||offered<=0)return 0;
        var d=soleOpening();if(d==null)return 0;
        var center=Vec3.atCenterOf(worldPosition);var axis=d.getAxis();
        for(int i=1;i<=4;i++){
            var test=center.relative(d,i);
            var box=AABB.ofSize(test,.8,.8,.8).inflate(axis==Direction.Axis.X?.5:i,axis==Direction.Axis.Y?.5:i,axis==Direction.Axis.Z?.5:i);
            for(var entity:w.getEntities((Entity)null,box,e->!(e instanceof LivingEntity))){
                long used=collect(entity,d,offered,simulate);if(used>0)return used;
            }
        }
        return Math.min(offered,MJ);
    }
}
