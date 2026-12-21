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

public final class Fabricator extends MotorSound {
    @Override int band(boolean active){return !active?0:solid&&!classic||mode==2?2:1;}
    private final boolean solid,classic;
    private int scrap,lastEnergy,consumed;
    Fabricator(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);solid=id.equals("mass_fabricator");classic=solid&&IC2Profile.classic();
    }
    @Override public String panel(Player p){return classic?"ic2:classic_mass_fabricator":super.panel(p);}
    public int scrap(){return scrap;}
    public int consumedScrap(){return consumed;}
    @Override public int comparator(){
        int n=getItem(INPUT).getCount();
        return n>0?1+n*14/64:scrap>0?1:0;
    }
    @Override boolean enabled(){return !powered();}
    @Override public boolean canPlaceItem(int slot,ItemStack stack){
        if(!solid&&slot==FLUID)return Vessels.refillable(stack,"ic2:uu_matter");
        return super.canPlaceItem(slot,stack);
    }
    private void amplify(int scale){
        var s=getItem(INPUT);
        int amount=s.is(ic("scrap"))?5000:s.is(ic("scrap_box"))?45000:0;
        if(amount>0&&scrap<10000*scale){scrap+=amount*scale;s.shrink(1);changed();}
    }
    @Override boolean perform(ServerLevel server){
        if(!enabled()){mode=0;return false;}
        if(!solid&&unloadTank(FLUID,OUT,0))active(server);
        if(energy<=0){mode=0;lastEnergy=0;return false;}
        if(solid&&!classic){
            amplify(10);
            int n=Math.min(Math.min(scrap,energy-consumed),EnergyGrid.power(tier));
            if(n>0){consumed+=n;scrap-=n;changed();}
            if(consumed>=baseMax&&energy>=baseMax&&output(OUT,1,List.of(of("ic2:matter")),true)){
                useEnergy(baseMax);consumed=0;return true;
            }
            return n>0;
        }
        mode=scrap>0?2:1;
        int n=Math.max(0,Math.min(scrap,energy-lastEnergy));
        if(n>0){energy+=5*n;scrap-=n;changed();}
        amplify(1);
        boolean generated=energy>=baseMax&&(classic?output(OUT,1,List.of(of("ic2:matter")),true):
            tank(0).fill("ic2:uu_matter",1,true)>0);
        if(generated)useEnergy(baseMax);
        boolean work=n>0||energy!=lastEnergy||generated;
        lastEnergy=energy;
        return work;
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        scrap=in.getIntOr("Scrap",0);consumed=in.getIntOr("ConsumedScrap",0);
        lastEnergy=in.getIntOr("PreviousEU",energy);
        if(!solid||classic)energy=Math.clamp(in.getIntOr("EU",energy),0,baseMax+275000);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        out.putInt("Scrap",scrap);out.putInt("ConsumedScrap",consumed);out.putInt("PreviousEU",lastEnergy);
    }
}
