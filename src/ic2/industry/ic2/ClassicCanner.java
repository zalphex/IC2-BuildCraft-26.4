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

import net.minecraft.core.component.DataComponents;

/** Food, a six-stage fuel mixture or a solid charge for the foam pack. */
final class ClassicCanner extends IndustrialMachine {
    private static final int[] SLOTS={INPUT,SECOND,OUT};
    private static final int FOOD=1,FUEL_MIX=2,FOAM=3;
    ClassicCanner(BlockEntityType<Machine> type,BlockPos pos,BlockState state){super(type,pos,state);}
    @Override public String panel(Player p){return "ic2:classic_canner";}
    @Override public int[] getSlotsForFace(Direction side){return SLOTS;}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack s,Direction face){return slot==OUT;}
    private int job(ItemStack stack){
        if(stack.is(ic("tin_can")))return FOOD;
        if(stack.is(ic("empty_fuel_can"))||stack.is(ic("jetpack")))return FUEL_MIX;
        if(stack.is(ic("cf_pack")))return FOAM;
        return 0;
    }
    @Override public boolean canPlaceItem(int slot,ItemStack s){
        if(slot==DISCHARGE)return super.canPlaceItem(slot,s);
        if(s.isEmpty())return false;
        return slot==INPUT?job(s)!=0:slot==SECOND;
    }
    private int fuel(ItemStack s){
        if(s.is(ic("coalfuel_cell")))return 2548;
        if(s.is(ic("biofuel_cell")))return 868;
        if(aux<=0)return 0;
        if(s.is(Items.REDSTONE))return (int)(aux*.2);
        if(s.is(Items.GLOWSTONE_DUST))return (int)(aux*.3);
        if(s.is(Items.GUNPOWDER))return (int)(aux*.4);
        return 0;
    }
    private boolean stop(){
        if(running()&&progress>0&&level instanceof ServerLevel w)FactorySounds.play(w,worldPosition,"interruptone");
        if(mode!=FUEL_MIX){progress=0;aux=0;}
        return false;
    }
    @Override boolean perform(ServerLevel server){
        var holder=getItem(INPUT);var ingredient=getItem(SECOND);
        mode=job(holder);
        if(mode==0||ingredient.isEmpty())return stop();
        int fill=1,units=1;
        switch(mode){
            case FOOD->{
                int value=Canner.FOOD.getOrDefault(Stacks.id(ingredient),0);
                if(value==0)return stop();
                fill=Math.max(1,-value);units=Math.max(1,value);duration=50*units;
                if(holder.getCount()<units||ingredient.getCount()<fill||!getItem(OUT).isEmpty()
                    &&!output(OUT,1,List.of(of("ic2:filled_tin_can",units)),false))return stop();
            }
            case FUEL_MIX->{
                duration=600;
                if(fuel(ingredient)<=0||!getItem(OUT).isEmpty())return stop();
            }
            case FOAM->{
                duration=50;
                if(!ingredient.is(ic("pellet"))||ClassicFoam.contents(holder)>258||!getItem(OUT).isEmpty())return stop();
            }
        }
        if(energy<1)return false;
        --energy;
        ++progress;
        if(mode==FUEL_MIX&&progress%100==0){aux+=fuel(ingredient);ingredient.shrink(1);}
        if(progress<duration)return true;
        switch(mode){
            case FOOD->{
                output(OUT,1,List.of(of("ic2:filled_tin_can",units)),true);
                ingredient.shrink(fill);holder.shrink(units);
            }
            case FUEL_MIX->{
                ItemStack result;
                if(holder.is(ic("jetpack"))){
                    result=FluidGear.with(holder,"ic2:biogas",Math.min(30000,volume(holder)+aux));
                }else{
                    result=of("ic2:filled_fuel_can");
                    update(result,t->t.putInt("value",aux));
                    result.set(DataComponents.COOKING_FUEL,Equipment.fuel(2*aux));
                }
                holder.shrink(1);setItem(OUT,result);
            }
            case FOAM->{
                ingredient.shrink(1);
                int stored=ClassicFoam.contents(holder)+2;
                ClassicFoam.store(holder,stored);
                if(ingredient.isEmpty()||stored>258)setItem(OUT,removeItemNoUpdate(INPUT));
            }
        }
        progress=aux=0;
        return true;
    }
}
