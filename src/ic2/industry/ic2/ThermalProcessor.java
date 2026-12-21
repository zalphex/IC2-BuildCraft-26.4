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

final class ThermalProcessor extends IndustrialMachine {
    ThermalProcessor(BlockEntityType<Machine> type,BlockPos pos,BlockState state) {
        super(type,pos,state);
        targetHeat=id.equals("blast_furnace")?50000:Balance.FERMENT_HU.get();
    }
    private boolean blast(ServerLevel world){
        int gained=0;
        if((!getItem(INPUT).isEmpty()||progress>0||powered())&&heat<=targetHeat)
            gained=Drive.heat(world,worldPosition,facing(),targetHeat-heat+100);
        heat=gained>0?heat+gained:Math.max(0,heat-1);
        if(gained>0)active(world);
        var r=recipe(world,INPUT,id);
        boolean can=r!=null&&output(OUT,2,r.products(),false);
        if(!can)progress=0;
        boolean hot=can&&heat>=targetHeat;
        if(hot) {
            duration=r.duration();
            if(tank(0).amount()>=r.fluid()){
                tank(0).drain(r.fluid(),true);progress++;
                if(progress>=duration){
                    getItem(INPUT).shrink(r.cost());
                    output(OUT,2,r.products(),true);
                    progress=0;setChanged();
                }
            }else hot=false;
        }
        if(loadTank(FLUID,EMPTY,0))active(world);
        return hot;
    }
    private boolean ferment(ServerLevel world){
        if(loadTank(FLUID,EMPTY,0)|unloadTank(CAN,FILLED,1))active(world);
        if(progress>=duration){
            if(!output(OUT,1,List.of(of("ic2:fertilizer")),true))return false;
            progress-=duration;
        }
        int cost=Balance.FERMENT_INPUT.get(),output=Balance.FERMENT_OUTPUT.get();
        if(tank(0).amount()<cost||tank(1).fill("ic2:biogas",output,false)!=output)return false;
        int gained=Drive.heat(world,worldPosition,facing(),100);
        heat+=gained;
        if(heat>=targetHeat){
            heat-=targetHeat;tank(0).drain(cost,true);tank(1).fill("ic2:biogas",output,true);progress+=cost;
            return true;
        }
        return gained>0;
    }
    @Override boolean perform(ServerLevel world){return id.equals("blast_furnace")?blast(world):ferment(world);}
}
