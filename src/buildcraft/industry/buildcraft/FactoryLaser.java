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


/** The 8.0.0 aiming volume is a stepped square cone of depth six. A path is traced
 * from the receiving table toward the laser, using the original three error accumulators. */
public final class FactoryLaser extends Powered {
    public static final long PEAK=4*MJ;
    private static long revision;
    static void invalidate(){revision++;}
    private final List<BlockPos> possible=new ArrayList<>();
    private final long[] history=new long[100];
    private long seen=-1,nextChoice,sum,average;
    private Direction lastFace;
    private BlockPos target;
    FactoryLaser(BlockPos p,BlockState s){super(p,s,0,1024*MJ);}
    public long rate(){return average;}
    public BlockPos target(){return target;}
    @Override public boolean wrench(Player player,BlockHitResult hit){
        turn(hit.getDirection()==facing()?facing().getOpposite():hit.getDirection());return true;
    }
    private boolean inside(BlockPos p){
        var delta=p.subtract(worldPosition);
        int distance=facing().getAxis().choose(delta.getX(),delta.getY(),delta.getZ())*facing().getAxisDirection().getStep();
        if(distance<1||distance>6)return false;
        int x=delta.getX()-distance*facing().getStepX();
        int y=delta.getY()-distance*facing().getStepY();
        int z=delta.getZ()-distance*facing().getStepZ();
        return Math.abs(x)<distance&&Math.abs(y)<distance&&Math.abs(z)<distance;
    }
    /** Every possible target, including obscured ones. Shares the laser's exact path test. */
    public void trace(java.util.function.BiConsumer<BlockPos,Boolean> sample){
        Direction forward=facing();
        Direction i=forward.getAxis()==Direction.Axis.X?Direction.UP:Direction.EAST;
        Direction j=forward.getAxis()==Direction.Axis.Z?Direction.UP:Direction.SOUTH;
        for(int d=1;d<=6;d++){
            var mid=worldPosition.relative(forward,d);
            for(int x=1-d;x<d;x++)for(int y=1-d;y<d;y++){
                var p=mid.relative(i,x).relative(j,y);
                sample.accept(p,visible(p));
            }
        }
    }
    public boolean visible(BlockPos p){
        if(!inside(p)||level==null)return false;
        var d=worldPosition.subtract(p);
        int x=Math.abs(d.getX()),y=Math.abs(d.getY()),z=Math.abs(d.getZ()),n=x+y+z;
        int a=n/2,b=a,c=a;
        var step=p.mutable();
        for(int i=0;i<n;i++){
            a+=x;b+=y;c+=z;
            boolean changed=false;
            if(a>=n){a-=n;step.move(Integer.signum(d.getX()),0,0);changed=true;}
            if(b>=n){b-=n;step.move(0,Integer.signum(d.getY()),0);changed=true;}
            if(c>=n){c-=n;step.move(0,0,Integer.signum(d.getZ()));changed=true;}
            if(step.equals(worldPosition))return true;
            if(changed&&(!level.isLoaded(step)||!level.isEmptyBlock(step)))return false;
        }
        return true;
    }
    private void scan(ServerLevel w){
        possible.clear();seen=revision;lastFace=facing();
        int x=worldPosition.getX(),z=worldPosition.getZ();
        for(int a=(x-6)>>4;a<=(x+6)>>4;a++)for(int b=(z-6)>>4;b<=(z+6)>>4;b++){
            var chunk=w.getChunkSource().getChunkNow(a,b);if(chunk==null)continue;
            for(var entity:chunk.getBlockEntities().values())if(entity instanceof LaserTable table&&inside(table.getBlockPos()))
                possible.add(table.getBlockPos());
        }
    }
    private LaserTable find(ServerLevel w,BlockPos p){
        return p!=null&&w.isLoaded(p)&&w.getBlockEntity(p) instanceof LaserTable table&&!table.isRemoved()
            &&table.needed()>0&&visible(p)?table:null;
    }
    private LaserTable choose(ServerLevel w){
        if(seen!=revision||lastFace!=facing())scan(w);
        LaserTable table=find(w,target);
        if(table!=null&&w.getGameTime()<nextChoice)return table;
        int count=0;table=null;
        for(var p:possible){
            var candidate=find(w,p);
            if(candidate!=null&&w.getRandom().nextInt(++count)==0)table=candidate;
        }
        if(table!=null)nextChoice=w.getGameTime()+10+w.getRandom().nextInt(21);
        return table;
    }
    @Override protected boolean work(ServerLevel w){
        var previous=target;var table=choose(w);
        target=table==null?null:table.getBlockPos();
        long used=0,old=average;
        if(table!=null){
            long max=Math.min(PEAK,PEAK*(micro+PEAK)/(limit/2));
            used=table.receiveLaser(Math.min(micro,max));
            if(used>0){micro-=used;active(w);}
            int i=(int)(w.getGameTime()%100);
            sum-=history[i];history[i]=used;sum+=used;
            average=sum/100;
        }else if(sum>0){Arrays.fill(history,0);sum=average=0;}
        if(!Objects.equals(previous,target)||old!=average&&(old==0||average==0||w.getGameTime()%4==0))sync();
        return used>0;
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        target=in.read("Target",BlockPos.CODEC).orElse(null);seen=-1;
        var n=in.getIntArray("History").orElseGet(()->new int[0]);sum=0;
        for(int i=0;i<history.length;i++){history[i]=i<n.length?Math.clamp(n[i],0L,PEAK):0;sum+=history[i];}
        average=sum/100;
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        if(target!=null)out.store("Target",BlockPos.CODEC,target);
        if(sum>0)out.putIntArray("History",Arrays.stream(history).mapToInt(i->(int)i).toArray());
    }
    @Override protected void writeDisplay(CompoundTag tag,HolderGetter.Provider reg){
        if(target!=null)tag.store("Target",BlockPos.CODEC,target);
        tag.putLong("Average",average);
    }
    @Override public void handleUpdateTag(ValueInput in){target=in.read("Target",BlockPos.CODEC).orElse(null);average=in.getLongOr("Average",0);}
}
