package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import static industry.ic2.Stacks.*;

public final class FluidRouter extends IndustrialMachine {
    private static final Direction[] DIRECTIONS=Direction.values();
    private final ArrayList<Direction> priority=new ArrayList<>(5);
    private final Direction[] neighbors=new Direction[5];
    private final boolean regulated,weighted;
    private Direction lastFace;
    FluidRouter(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);
        regulated=id.equals("fluid_regulator");weighted=id.equals("weighted_fluid_distributor");
        cursor=Math.floorMod(pos.hashCode(),20);
    }
    public List<Direction> priority(){return List.copyOf(priority);}
    public int rate(){return aux;}
    @Override public boolean mayFill(int i,Direction from){
        return from==null||((regulated||mode==1)?from!=facing():from==facing());
    }
    @Override public boolean canPlaceItem(int slot,ItemStack s){
        if(slot==FLUID&&!regulated)return Vessels.refillable(s,tank(0).fluid());
        return super.canPlaceItem(slot,s);
    }
    @Override public void action(int event,Player p){
        if(regulated){
            if(event==1001)mode=1;
            else if(event==1002)mode=0;
            else aux=Math.clamp((long)aux+event,0,1000);
        }else if(weighted){
            if(event>=64&&event<64+priority.size())priority.remove(event-64);
            else {
                if(event<0||event/10>priority.size()||event%10>5)return;
                var dir=DIRECTIONS[event%10];
                if(dir==facing())return;
                priority.remove(dir);
                priority.add(Math.min(event/10,priority.size()),dir);
            }
        }else mode=1-mode;
        invalidateCapabilities();setChanged();
    }
    private int send(ServerLevel world,Direction dir,int amount,boolean simulate){
        var t=tank(0);
        int n=Liquids.insert(world,worldPosition.relative(dir),dir.getOpposite(),t.fluid(),Math.min(amount,t.amount()),simulate);
        if(n>0&&!simulate)t.drain(n,true);
        return n;
    }
    private boolean regulate(ServerLevel world) {
        if(loadTank(FLUID,EMPTY,0))active(world);
        if(cursor++%20!=0&&mode==0)return false;
        if(aux<=0||energy<10||tank(0).amount()<=0)return false;
        if(send(world,facing(),aux,false)<=0)return false;
        useEnergy(10);return true;
    }
    @Override boolean perform(ServerLevel server){
        if(facing()!=lastFace){
            lastFace=facing();
            if(priority.remove(lastFace))changed();
            invalidateCapabilities();
        }
        if(regulated)return regulate(server);
        if(unloadTank(FLUID,EMPTY,0))active(server);
        int before=tank(0).amount();
        if(before==0)return false;
        if(weighted){
            for(var side:priority){
                send(server,side,tank(0).amount(),false);
                if(tank(0).amount()==0)break;
            }
        }else if(mode==1)send(server,facing(),before,false);
        else {
            int n=0;
            for(var side:DIRECTIONS)if(side!=facing()&&send(server,side,before,true)>0)neighbors[n++]=side;
            while(n>0&&tank(0).amount()>0){
                int request=tank(0).amount()/n;
                int retained=0;
                for(int i=0;i<n&&tank(0).amount()>0;i++){
                    var d=neighbors[i];
                    int sent=send(server,d,request==0?tank(0).amount():request,false);
                    if(request>0&&sent==request)neighbors[retained++]=d;
                }
                n=retained;
            }
        }
        return tank(0).amount()!=before;
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        priority.clear();
        int bits=in.getIntOr("Priority",0);
        for(int index=0;index<5;index++,bits>>>=3){
            int n=(bits&7)-1;
            if(n>=0&&n<DIRECTIONS.length&&!priority.contains(DIRECTIONS[n]))priority.add(DIRECTIONS[n]);
        }
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        int bits=0;for(int i=0;i<priority.size();i++)bits|=(priority.get(i).ordinal()+1)<<(i*3);
        out.putInt("Priority",bits);
    }
}
