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

public final class Distiller extends Powered {
    public static final long MAX=6*MJ;
    private final Refinery.Access recipes=new Refinery.Access();
    private long paid;
    private boolean ready;
    private final long[] history=new long[100];
    private long sum,displayPower;
    public Distiller(BlockPos pos,BlockState s){
        super(pos,s,0,1024*MJ);
        addTank("in",4000,true,false,f->recipes.get(level).distilling.containsKey(f));
        addTank("gasOut",4000,false,true,f->true);
        addTank("liquidOut",4000,false,true,f->true);
    }
    public long paid(){return paid;}
    public boolean ready(){return ready;}
    public long powerAverage(){return displayPower;}
    private float last,phase;
    public void clientTick(){
        last=phase;
        phase=running()?phase+.06f*displayPower/MAX:Math.max(0,phase-.01f);
        if(phase>=1.5&&last>=1.5){phase--;last--;}
    }
    public float phase(float t){return last+(phase-last)*t;}
    @Override public boolean mayFill(int i,Direction d){return i==0&&(d==null||!d.getAxis().isVertical());}
    @Override public boolean mayDrain(int i,Direction d){return i==1&&(d==null||d==Direction.UP)||i==2&&(d==null||d==Direction.DOWN);}
    @Override protected boolean work(ServerLevel world){
        int bucket=(int)(world.getGameTime()%100);
        sum-=history[bucket];history[bucket]=0;
        var in=tank(0);var upper=tank(1);var lower=tank(2);
        var r=recipes.get(world).distilling.get(in.fluid());
        ready=r!=null&&in.amount()>=r.amount()
            &&upper.fill(r.gas(),r.upper(),false)==r.upper()&&lower.fill(r.liquid(),r.lower(),false)==r.lower();
        boolean run=false;
        if(!ready){
            if(paid>0){micro=Math.min(limit,micro+paid);paid=0;changed();}
        }else{
            long request=Math.min(MAX,MAX*(micro+MAX)/(limit/2)),power=Math.min(micro,request);
            micro-=power;paid+=power;run=power>0;
            history[bucket]=request;sum+=request;
            if(paid>=r.cost()){
                paid-=r.cost();
                in.drain(r.amount(),true);
                upper.fill(r.gas(),r.upper(),true);lower.fill(r.liquid(),r.lower(),true);
                run=true;
            }
        }
        if(run){
            active(world);
            if(owner!=null&&Milestones.extra()&&(earned==null||!earned.contains("heating_and_distilling"))){
                for(var d:Direction.values())if(world.getBlockEntity(worldPosition.relative(d)) instanceof Exchanger e&&e.length()>=3){
                    Milestones.grant(this,"heating_and_distilling");break;
                }
            }
        }
        long scale=r==null?1:1+r.cost()/Integer.MAX_VALUE;
        progress=Math.clamp(paid/scale,0,Integer.MAX_VALUE);duration=r==null?0:(int)(r.cost()/scale);
        boolean fluid=fluidChanged(world,Settings.updateFactor());
        if(fluid||displayPower!=sum/100&&(sum==0||displayPower==0||world.getGameTime()%Settings.updateFactor()==0)){displayPower=sum/100;sync();}
        return run;
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        paid=Math.clamp(in.getLongOr("Prepaid",0),0L,100000*MJ);
        int[] values=in.getIntArray("Average").orElse(new int[0]);sum=0;
        for(int i=0;i<history.length;i++){history[i]=i>=values.length?0:Math.clamp(values[i],0L,MAX);sum+=history[i];}
        displayPower=sum/100;
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);out.putLong("Prepaid",paid);
        out.putIntArray("Average",Arrays.stream(history).mapToInt(i->(int)i).toArray());
    }
    @Override protected void writeDisplay(CompoundTag tag,HolderGetter.Provider reg){super.writeDisplay(tag,reg);tag.putLong("Average",displayPower);}
    @Override public void handleUpdateTag(ValueInput in){super.handleUpdateTag(in);displayPower=in.getLongOr("Average",0);}
    @Override public void readings(Readings d){super.readings(d);d.putDouble(Readings.A,displayPower/(double)MJ);d.put(Readings.C,ready);}
}
