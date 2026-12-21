package industry.ic2;

import static industry.ic2.Stacks.*;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** The original cell-based buffer exchanges energy directly with the first adjacent storage unit. */
final class ClassicElectrolyzer extends IndustrialMachine {
    private static final int[] SLOTS={INPUT,SECOND};
    private IndustrialMachine store;
    private int age;
    ClassicElectrolyzer(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);
        age=pos.hashCode()&15;
    }
    @Override public String panel(Player p){return "ic2:classic_electrolyzer";}
    @Override public int comparator(){return Math.clamp(15L*energy/20000,0,15);}
    @Override public int[] getSlotsForFace(Direction side){return SLOTS;}
    @Override public boolean canPlaceItem(int slot,ItemStack s){
        return slot==INPUT&&s.is(ic("water_cell"))||slot==SECOND&&s.is(ic("electrolyzed_water_cell"));
    }
    private boolean side(int slot,Direction face){
        return slot==INPUT&&face==Direction.UP||slot==SECOND&&face==Direction.DOWN;
    }
    @Override public boolean canPlaceItemThroughFace(int slot,ItemStack s,Direction face){
        return side(slot,face)&&canPlaceItem(slot,s);
    }
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack s,Direction face){return side(slot,face);}
    private IndustrialMachine adjacent(ServerLevel w){
        for(var face:Direction.values()){
            BlockPos p=worldPosition.relative(face);
            if(w.isLoaded(p)&&w.getBlockEntity(p) instanceof IndustrialMachine m&&m.isStorage())return m;
        }
        return null;
    }
    private boolean ready(int take,int give){
        var s=getItem(give);
        return canPlaceItem(take,getItem(take))&&(s.isEmpty()||canPlaceItem(give,s)&&s.getCount()<s.getMaxStackSize());
    }
    private void convert(int take,int give,String product){
        getItem(take).shrink(1);
        if(getItem(give).isEmpty())setItem(give,of(product));else getItem(give).grow(1);
    }
    @Override boolean perform(ServerLevel server){
        if((++age&15)==0)store=adjacent(server);
        if(store==null||store.isRemoved()||!server.isLoaded(store.getBlockPos())){store=null;return false;}
        int rate=switch(store.tier()){case 2->8;case 3->32;case 4->128;default->2;};
        long fraction=10L*store.energy();
        if(fraction>=7L*store.energyCapacity()&&ready(INPUT,SECOND)){
            int pulled=store.takeEnergy(rate);
            if(pulled<=0)return false;
            energy+=pulled;
            if(energy>=20000){energy-=20000;convert(INPUT,SECOND,"ic2:electrolyzed_water_cell");}
        }else if(fraction<=3L*store.energyCapacity()){
            if(energy>0)energy-=store.putEnergy(Math.min(rate,energy));
            else if(ready(SECOND,INPUT)){
                convert(SECOND,INPUT,"ic2:water_cell");
                energy=12000+2000*store.tier();
            }else return false;
        }else return false;
        store.renew(server);
        return true;
    }
}
