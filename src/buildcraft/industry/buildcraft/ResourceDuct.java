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


/** Common wooden extraction, iron routing and the two filter windows. */
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

public abstract class ResourceDuct extends Duct implements Joules {
    protected int filter;
    ResourceDuct(BlockPos pos,BlockState s){
        super(pos,s);
        ghostSlots(switch(material){case "diamond"->54;case "diamond_wood"->9;case "emzuli"->4;default->0;});
    }
    public boolean drawsPower(){return extractor();}
    @Override public Joules receiver(Direction side){return drawsPower()&&(!blocked(side)||plug(side).id.equals("power_adapter"))?this:null;}
    @Override public boolean fromRedstone(){return true;}
    @Override public long demand(){return accept(512*MJ,true);}
    @Override public long accept(long offered,boolean simulate){
        if(!extractor()||!(level instanceof ServerLevel w)||isRemoved()||offered<=0
            ||!connected(selected)||pipe(selected)!=null)return 0;
        var pos=worldPosition.relative(selected);
        if(!w.isLoaded(pos))return 0;
        long cost=spec.flow()==Flow.ITEM?Settings.mjPerItem.get():Settings.mjPerMillibucket.get();
        int max=Math.clamp(offered/cost,0,Integer.MAX_VALUE);if(max==0)return 0;
        int n=pull(w,pos,selected,max,simulate,null);
        if(n>0&&!simulate)active(w);
        return n*cost;
    }
    protected abstract int pull(ServerLevel w,BlockPos from,Direction side,int max,boolean simulate,TransactionContext parent);
    int paidExtraction(int rf,long quantum,TransactionContext parent){
        if(!extractor()||!(level instanceof ServerLevel w)||isRemoved()||rf<=0
            ||!connected(selected)||pipe(selected)!=null)return 0;
        var pos=worldPosition.relative(selected);
        if(!w.isLoaded(pos))return 0;
        long cost=spec.flow()==Flow.ITEM?Settings.mjPerItem.get():Settings.mjPerMillibucket.get();
        long a=cost,b=quantum;
        while(b>0){long r=a%b;a=b;b=r;}
        // Match whole items or millibuckets to whole RF. If fewer than the
        // requested resources remain, retry the largest exact subset once.
        int lot=(int)(quantum/a);
        int max=Math.clamp(rf*quantum/cost,0,Integer.MAX_VALUE);
        for(int pass=0;pass<2&&max>=lot;pass++){
            try(var part=Transaction.open(parent)){
                int n=pull(w,pos,selected,max-max%lot,false,part);
                if(n==0)return 0;
                if(n%lot==0){part.commit();return (int)(n*cost/quantum);}
                max=n-n%lot;
            }
        }
        return 0;
    }
    protected final Direction soleOpening(){
        Direction only=null;
        for(var d:ALL)if(connected(d)){
            if(only!=null)return null;
            only=d.getOpposite();
        }
        return only;
    }
    public int currentFilter(){return filter;}
    @Override public void action(int event,Player p){
        if(material.equals("diamond_wood")&&event>=0&&event<(spec.flow()==Flow.ITEM?3:2)){
            mode=event;changed();
        }
    }
    @Override public void readings(Readings data){
        super.readings(data);data.put(Readings.A,currentFilter());
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        filter=Math.clamp(in.getIntOr("Filter",0),0,8);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);out.putInt("Filter",filter);
    }
}
