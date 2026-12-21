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


/** A table is a laser target only. None of its faces offer a direct MJ socket. */
public abstract class LaserTable extends Station {
    private final long[] history=new long[120];
    private long sum,latest;
    private boolean dirty=true;
    private java.lang.ref.WeakReference<net.minecraft.world.item.crafting.RecipeMap> recipes;
    LaserTable(BlockPos pos,BlockState s,int slots){super(pos,s,slots);limit=Long.MAX_VALUE;}
    @Override public void onLoad(){super.onLoad();if(level instanceof ServerLevel)FactoryLaser.invalidate();}
    @Override public void setRemoved(){if(level instanceof ServerLevel)FactoryLaser.invalidate();super.setRemoved();}
    @Override public void setChanged(){super.setChanged();dirty=true;}
    protected void planChanged(){dirty=true;changed();}
    public abstract long target();
    protected abstract void updatePlan(ServerLevel w);
    protected abstract boolean complete(ServerLevel w);
    public long needed(){return Math.max(0,target()-micro);}
    public long average(){return sum/history.length;}
    @Override public int energyCapacity(){return (int)Math.min(Integer.MAX_VALUE,target()/MJ);}
    public long receiveLaser(long value){
        if(value<=0||isRemoved())return 0;
        long used=Math.min(needed(),value);
        if(used>0){micro+=used;latest+=used;if(level instanceof ServerLevel w)active(w);}
        return used;
    }
    @Override protected boolean work(ServerLevel w){
        var map=w.recipeAccess().recipeMap();
        if(recipes==null||!recipes.refersTo(map)){dirty=true;recipes=new java.lang.ref.WeakReference<>(map);}
        if(dirty||w.getGameTime()%20==0){updatePlan(w);dirty=false;}
        var goal=target();int index=(int)(w.getGameTime()%history.length);
        boolean running=latest>0;
        sum-=history[index];history[index]=latest;sum+=latest;latest=0;
        if(goal==0){
            if(micro>0||sum>0){micro=sum=0;Arrays.fill(history,0);changed();}
        }else if(micro>=goal){
            updatePlan(w);
            if(goal==target()&&complete(w)){
                micro-=goal;active(w);running=true;updatePlan(w);
            }
        }
        progress=(int)Math.min(Integer.MAX_VALUE,micro/1000);
        duration=(int)Math.min(Integer.MAX_VALUE,target()/1000);
        return running;
    }
    @Override public void readings(Readings data){
        super.readings(data);
        data.put(Readings.ENERGY,energy());data.put(Readings.CAPACITY,energyCapacity());
        data.putDouble(Readings.I,micro/(double)MJ);data.putDouble(Readings.K,target()/(double)MJ);
        data.put(Readings.PRODUCTION,(int)Math.min(Integer.MAX_VALUE,(average()+MJ/20-1)/(MJ/10)));
    }
    @Override protected void loadAdditional(ValueInput in){super.loadAdditional(in);dirty=true;}
    @Override public Component status(){
        return getName().copy().append(String.format(Locale.ROOT," %.2f / %.2f MJ",micro/(double)MJ,target()/(double)MJ));
    }
}
