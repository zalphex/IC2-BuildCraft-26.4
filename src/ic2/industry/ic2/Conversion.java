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

/** Offer the available HU or KU, and draw only the units actually requested by the EU grid. */
final class Conversion extends IndustrialMachine {
    private final Drive.Kind kind;
    private double rate;
    private Drive input;
    Conversion(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);
        kind=id.equals("kinetic_generator")?Drive.Kind.KU:Drive.Kind.HU;
        outputTier=2;
    }
    @Override boolean sends(Direction side){return side!=facing()&&super.sends(side);}
    @Override boolean perform(ServerLevel server){
        input=Drive.at(server,worldPosition,facing());
        var side=facing().getOpposite();
        int raw=input==null?0:input.draw(kind,side,input.bandwidth(kind,side),true);
        rate=kind==Drive.Kind.KU?0.25*Balance.KINETIC.get():0.5*Balance.STIRLING.get();
        produced=(int)(raw*rate);
        outputTier=2;while(outputTier<14&&EnergyGrid.power(outputTier)<produced)outputTier++;
        return sent()>0;
    }
    @Override void debit(int amount,long tick){
        if(input!=null&&amount>0&&rate>0)input.draw(kind,facing().getOpposite(),(int)Math.ceil(amount/rate),false);
        super.debit(amount,tick);
    }
}
