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


import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.*;

/** Demand travels upstream and energy downstream. Frames are advanced before any cross-tile
 * write so the propagation speed is independent of the order the server ticks the pipes. */
public final class PowerDuct extends Duct {
    private static final long SAFE=Long.MAX_VALUE/12;
    private final long[] query=new long[6],futureQuery=new long[6],held=new long[6],future=new long[6];
    private final int[] view=new int[6],flow=new int[6];
    private final long[] moved=new long[6];
    private final Input[] inputs=new Input[6];
    private final boolean rf;
    private final long rate;
    private long frame=Long.MIN_VALUE;
    public PowerDuct(BlockPos pos,BlockState s){
        super(pos,s);
        rf=spec.flow()==Flow.RF;
        rate=rf&&!Settings.rfPipes()?0L:Settings.rate(spec)*(rf?1L:MJ);
    }
    @Override public String unit(){return rf?"RF":Settings.unit();}
    public long maximum(){return shift==6?0:rate>>shift;}
    public int baseLimit(){return (int)(rate/(rf?1:Settings.displayedUnit()));}
    public int displayLimit(){return (int)(maximum()/(rf?1:Settings.displayedUnit()));}
    public void limit(int shift){
        if(!limiter()||shift<0||shift>6||shift==this.shift)return;
        this.shift=shift;changed();sync();
    }
    public long stored(){
        long sum=0;
        for(int i=0;i<6;i++)sum+=held[i]+future[i];
        return sum;
    }
    public long requested(Direction except){
        long sum=0;
        for(int i=0;i<6;i++)if(ALL[i]!=except)sum+=query[i];
        return sum;
    }
    public int intensity(Direction side){return view[side.ordinal()];}
    public int direction(Direction side){return flow[side.ordinal()];}
    @Override public Component status(){
        return super.status().copy().append("  "+displayLimit()+" "+unit()+"/t  "+
            String.format(Locale.ROOT,"%.3f",stored()/(rf?1.0:Settings.displayedUnit()))+" "+unit());
    }
    private void step(){
        long tick=level.getGameTime();if(tick==frame)return;
        frame=tick;
        for(int i=0;i<6;i++){
            query[i]=futureQuery[i];futureQuery[i]=0;held[i]+=future[i];future[i]=0;
        }
    }
    private void request(Direction side,long amount){
        if(amount<=0)return;step();
        int i=side.ordinal();
        futureQuery[i]=Math.min(maximum(),futureQuery[i]+Math.min(amount,maximum()));
    }
    private long room(int i){
        long space=SAFE-held[i]-future[i];
        return rf?Math.max(0,Math.min(space,maximum()-future[i])):space;
    }
    private long queue(int i,long sent){
        if(sent<=0||isRemoved())return 0;
        step();
        long used=Math.min(sent,room(i));
        if(used>0){future[i]+=used;changed();}
        return used;
    }
    private Input input(Direction d){
        if(!spec.input()||d==null||blocked(d))return null;
        int i=d.ordinal();
        if(inputs[i]==null)inputs[i]=new Input(i);
        return inputs[i];
    }
    @Override public Joules receiver(Direction d){return rf?null:input(d);}
    @Override public EnergyHandler rf(Direction d){return rf&&Settings.rfPipes()?input(d):null;}
    private final class Input extends SnapshotJournal<Long> implements EnergyHandler,Joules {
        final int index;
        Input(int i){index=i;}
        @Override public long demand(){return isRemoved()?0:requested(ALL[index]);}
        @Override public long accept(long offered,boolean simulate){
            if(isRemoved()||offered<=0||level==null||blocked(ALL[index]))return 0;
            return simulate?Math.min(offered,room(index)):queue(index,offered);
        }
        public long getAmountAsLong(){return held[index]+future[index];}
        public long getCapacityAsLong(){return maximum();}
        public int extract(int n,TransactionContext tx){return 0;}
        public int insert(int n,TransactionContext tx){
            if(isRemoved()||n<=0||level==null||blocked(ALL[index]))return 0;
            step();int amount=(int)Math.min(n,room(index));if(amount<=0)return 0;
            updateSnapshots(tx);future[index]+=amount;return amount;
        }
        @Override protected Long createSnapshot(){return future[index];}
        @Override protected void revertToSnapshot(Long amount){future[index]=amount;}
        @Override protected void onRootCommit(Long before){changed();}
    }
    // Only positions are cached. The endpoint and its capability may change at any tick.
    private final BlockPos[] peers=new BlockPos[6];
    private BlockPos peer(Direction side){
        int i=side.ordinal();
        var pos=peers[i];
        if(pos==null)peers[i]=pos=worldPosition.relative(side);
        return pos;
    }
    private PowerDuct neighborPipe(Direction side){
        var pos=peer(side);
        if(level.isLoaded(pos)&&level.getBlockEntity(pos) instanceof PowerDuct other&&other.rf==rf&&other.connected(side.getOpposite())&&links(other))return other;
        return null;
    }
    private EnergyHandler flux(ServerLevel w,BlockPos pos,Direction face){
        return w.isLoaded(pos)?w.getCapability(Capabilities.Energy.BLOCK,pos,face):null;
    }
    private long send(ServerLevel w,Direction side,long amount){
        if(amount<=0||!connected(side))return 0;
        var back=side.getOpposite();
        var other=neighborPipe(side);
        if(other!=null)return other.queue(back.ordinal(),amount);
        var pos=peer(side);
        if(rf){
            var receiver=flux(w,pos,back);if(receiver==null)return 0;
            try(var tx=Transaction.open(null)){
                int used=receiver.insert((int)Math.min(Integer.MAX_VALUE,amount),tx);
                if(used>0)tx.commit();
                return used;
            }
        }
        var receiver=Joules.at(w,pos,back);
        return receiver==null?0:Math.clamp(receiver.accept(amount,false),0L,amount);
    }
    private long demand(ServerLevel w,Direction d){
        var pos=peer(d);var back=d.getOpposite();
        if(rf){
            var target=flux(w,pos,back);if(target==null)return 0;
            long room=target.getCapacityAsLong()-target.getAmountAsLong();if(room<=0)return 0;
            try(var tx=Transaction.open(null)){
                return target.insert((int)Math.min(Integer.MAX_VALUE,room),tx)>0?room:0;
            }
        }
        var receiver=Joules.at(w,pos,back);return receiver==null?0:receiver.demand();
    }
    private static long proportional(long amount,long part,long total){
        if(part>=total)return amount;
        if(amount<=Long.MAX_VALUE/part)return amount*part/total;
        return java.math.BigInteger.valueOf(amount).multiply(java.math.BigInteger.valueOf(part)).divide(java.math.BigInteger.valueOf(total)).longValueExact();
    }
    @Override protected boolean flow(ServerLevel w){
        if(rate==0)return false;
        step();boolean delivered=false,dirty=false;
        Arrays.fill(moved,0);
        long total=requested(null);
        if(total>0&&maximum()>0)for(int i=0;i<6;i++)if(held[i]>0){
            long remaining=total-query[i];
            boolean reverse=remaining<=0;
            if(reverse)remaining=query[i];
            for(int j=0;j<6&&held[i]>0&&remaining>0;j++)if((i!=j||reverse)&&query[j]>0){
                long n=proportional(held[i],query[j],remaining);remaining-=query[j];
                long used=send(w,ALL[j],n);if(used<=0)continue;
                held[i]-=used;moved[i]+=used;moved[j]-=used;
                delivered=true;
            }
        }
        if(delivered)active(w);
        for(int i=0;i<6;i++){
            Direction d=ALL[i];
            int value=moved[i]==0?0:(int)Math.min(MJ,Math.sqrt(Math.abs(moved[i])/(double)Math.max(1,maximum()))*MJ);
            int direction=Long.signum(moved[i]);
            if(view[i]!=value||flow[i]!=direction){view[i]=value;flow[i]=direction;dirty=true;}
            if(!connected(d)||maximum()==0)continue;
            var neighbor=neighborPipe(d);
            if(neighbor==null)request(d,demand(w,d));
            else if(total>query[i])neighbor.request(d.getOpposite(),total-query[i]);
        }
        if(dirty)sync();return delivered;
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        for(int i=0;i<6;i++){
            if(held[i]>0)out.putLong("Held"+i,held[i]);
            if(future[i]>0)out.putLong("Supply"+i,future[i]);
        }
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        for(int i=0;i<6;i++){
            held[i]=Math.clamp(in.getLongOr("Held"+i,0),0L,SAFE);
            future[i]=Math.clamp(in.getLongOr("Supply"+i,0),0L,SAFE-held[i]);
        }
        frame=Long.MIN_VALUE;
    }
    @Override protected void writeDisplay(CompoundTag tag,HolderGetter.Provider reg){
        super.writeDisplay(tag,reg);
        tag.putIntArray("Power",view.clone());tag.putIntArray("Direction",flow.clone());
    }
    @Override public void handleUpdateTag(ValueInput in){
        super.handleUpdateTag(in);
        in.getIntArray("Power").ifPresent(a->System.arraycopy(a,0,view,0,Math.min(a.length,6)));
        in.getIntArray("Direction").ifPresent(a->System.arraycopy(a,0,flow,0,Math.min(a.length,6)));
    }
}
