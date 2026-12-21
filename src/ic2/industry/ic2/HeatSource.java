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

/** HeatBuffer holds one delivery. Solid fuel continues to burn into a second store, as in IC2. */
public final class HeatSource extends IndustrialMachine implements Drive {
    public static final int EXCHANGER=18;
    private static final int[] TEN=java.util.stream.IntStream.range(0,10).toArray(),SIX={0,1,2,3,4,5};
    private final Kind kind;
    private final String material;
    private final int first,parts;
    private int clicks;
    private long deliveredAt=-1;
    HeatSource(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);
        kind=id.endsWith("_kinetic_generator")?Kind.KU:Kind.HU;
        material=switch(id){
            case "electric_heat_generator"->"coil";
            case "liquid_heat_exchanger"->"heat_conductor";
            case "electric_kinetic_generator"->"electric_motor";
            case "rt_heat_generator"->"rtg_pellet";
            default->"";
        };
        first=id.equals("liquid_heat_exchanger")?EXCHANGER:0;
        parts=material.isEmpty()?0:id.equals("rt_heat_generator")?6:10;
    }
    private int installed(){
        int n=0;
        for(int i=first;i<first+parts;i++)if(!getItem(i).isEmpty())n++;
        return n;
    }
    private int limit(){
        return switch(id){
            case "electric_kinetic_generator"->installed()*100;
            case "manual_kinetic_generator"->1000;
            case "solid_heat_generator"->(int)Math.round(20*Balance.HEAT_SOLID.get());
            case "electric_heat_generator","liquid_heat_exchanger"->installed()*10;
            case "rt_heat_generator"->{int n=installed();yield n==0?0:(int)((1<<n)*Balance.HEAT_RTG.get());}
            case "fluid_heat_generator"->{var f=Fuels.get(tank(0).fluid());yield f==null?0:f.heatPerTick();}
            default->0;
        };
    }
    @Override public int bandwidth(Kind requested,Direction side){
        if(requested!=kind||!id.equals("manual_kinetic_generator")&&side!=facing())return 0;
        return limit();
    }
    @Override public int draw(Kind requested,Direction side,int request,boolean simulate){
        if(requested!=kind||request<=0||!id.equals("manual_kinetic_generator")&&side!=facing())return 0;
        int n=Math.min(heat,kind==Kind.KU?Math.min(limit(),request):request);
        if(n>0&&!simulate){
            heat-=n;
            deliveredAt=level.getGameTime();
            produced=n;
            if(level instanceof ServerLevel server)active(server);
            setChanged();
        }
        return n;
    }
    @Override boolean accepts(Direction src){
        return super.accepts(src)&&(!id.equals("electric_kinetic_generator")||src!=facing());
    }
    @Override public int[] getSlotsForFace(Direction side){
        if(first>0)return super.getSlotsForFace(side);
        if(parts>0)return parts==6?SIX:TEN;
        return id.equals("manual_kinetic_generator")?NOTHING:BASIC;
    }
    @Override public boolean canPlaceItem(int slot,ItemStack s){
        if(slot>=first&&slot<first+parts)return s.is(ic(material));
        if(slot==INPUT&&id.equals("solid_heat_generator"))return burnValue(s)>0&&Stacks.volume(s)==0;
        if(slot==INPUT&&id.equals("fluid_heat_generator"))return Vessels.contains(s,tank(0)::accepts);
        return super.canPlaceItem(slot,s);
    }
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack stack,Direction side){
        return (slot<first||slot>=first+parts)&&super.canTakeItemThroughFace(slot,stack,side);
    }
    @Override public int slotLimit(int n){return n>=first&&n<first+parts?1:super.slotLimit(n);}
    @Override public boolean activate(Player player){
        if(!id.equals("manual_kinetic_generator"))return false;
        if(clicks<10&&player.getFoodData().getFoodLevel()>6){
            int n=player instanceof net.neoforged.neoforge.common.util.FakePlayer?20:400;
            heat=Math.min(1000,heat+n*(int)Math.round(Balance.KU_MANUAL.get()));clicks++;player.causeFoodExhaustion(0.25F);
            if(level instanceof ServerLevel server)active(server);
            setChanged();
        }
        return true;
    }
    private boolean solid(ServerLevel world,int space){
        int n=Math.clamp(space,0,aux);aux-=n;heat+=n;
        if(burn<=0&&heat==0&&output(OUT,1,List.of(of("ic2:ashes")),false))burn=totalBurn=consumeFuel(INPUT,false)/4;
        if(burn<=0)return false;
        aux=Math.clamp((long)aux+targetHeat,0,Integer.MAX_VALUE);
        if(--burn==0&&world.getRandom().nextBoolean())output(OUT,1,List.of(of("ic2:ashes")),true);
        return true;
    }
    private boolean fluid(ServerLevel world,int space){
        var f=Fuels.get(tank(0).fluid());
        boolean work=f!=null&&f.heatAmount()>0&&space>0;
        if(work){
            if(++progress==20){tank(0).drain(f.heatAmount(),true);progress=0;}
            heat+=f.heatPerTick();
        }
        if(loadTank(INPUT,OUT,0))active(world);
        return work;
    }
    private boolean exchanger(ServerLevel world,int space){
        var hot=tank(0);var cold=tank(1);
        String output=hot.is("minecraft:lava")?"ic2:pahoehoe_lava":"ic2:coolant";
        int cost=(int)Math.round(20*(hot.is("minecraft:lava")?Balance.HX_LAVA:Balance.HX_COOLANT).get());
        int n=cost>0&&space>=cost?cold.fill(output,Math.min(hot.amount(),space/cost),true):0;
        heat+=hot.drain(n,true)*cost;
        if(loadTank(FLUID,EMPTY,0)|unloadTank(CAN,FILLED,1))active(world);
        return n>0;
    }
    // Keep prepaid fractions of an EU in the saved machine, including the last partial charge.
    private boolean electric(int room,double rate,boolean thermal){
        if(rate<=0||room<=(thermal?0:1))return false;
        double budget=energy+fraction;
        int n=Math.min(room,(int)Math.floor(budget*rate+1.0e-9));
        if(thermal)n=Math.min(n,(int)Math.floor(budget/rate+1.0e-9));
        if(n<1)return false;
        double due=n/rate;
        int debit=Math.max(0,(int)Math.ceil(due-fraction-1.0e-9));
        if(!useEnergy(debit))return false;
        fraction=Math.max(0,fraction+debit-due);
        heat+=n;
        return true;
    }
    @Override boolean perform(ServerLevel server){
        if(server.getGameTime()-deliveredAt>1)produced=0;
        int max=targetHeat=limit(),space=max-heat;
        clicks=0;
        return switch(id){
            case "solid_heat_generator"->solid(server,space);
            case "fluid_heat_generator"->fluid(server,space);
            case "electric_kinetic_generator"->electric(1000-heat,4*Balance.KU_ELECTRIC.get(),false);
            case "electric_heat_generator"->electric(space,Balance.HEAT_ELECTRIC.get(),true);
            case "rt_heat_generator"->{if(space>0)heat+=space;yield space>0;}
            case "liquid_heat_exchanger"->exchanger(server,space);
            default->produced>0;
        };
    }
}
