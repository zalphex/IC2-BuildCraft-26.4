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

/** Three separate columns of consumables. Each tick examines one of 11 x 11 x 3 positions. */
final class ClassicFarm extends IndustrialMachine {
    private static final int[] SLOTS={18,19,20,21,22,23,24,25,26};
    ClassicFarm(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);
        cursor=12;
    }
    @Override public String panel(Player p){return "ic2:classic_cropmatron";}
    @Override public int[] getSlotsForFace(Direction side){return SLOTS;}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack s,Direction face){return false;}
    @Override public boolean canPlaceItem(int slot,ItemStack s){
        return slot>=18&&slot<27&&!s.isEmpty()&&s.is(ic(switch((slot-18)/3){
            case 0->"fertilizer";case 1->"hydration_cell";default->"weed_ex_cell";
        }));
    }
    private void compact(int start){
        for(int i=start;i<start+2;i++){
            for(int j=i+1;j<start+3;j++){
                ItemStack a=getItem(i),b=getItem(j);
                if(b.isEmpty())continue;
                if(a.isEmpty()){
                    setItem(i,removeItemNoUpdate(j));
                    continue;
                }
                if(a.getCount()==a.getMaxStackSize())break;
                if(ItemStack.isSameItemSameComponents(a,b)){
                    int take=Math.min(b.getCount(),a.getMaxStackSize()-a.getCount());
                    a.grow(take);b.shrink(take);changed();
                }
            }
        }
    }
    @Override boolean perform(ServerLevel server){
        compact(18);compact(21);compact(24);
        if(energy<31)return false;
        int next=(cursor+1)%363;
        var pos=worldPosition.offset(next%11-5,next/121-1,next/11%11-5);
        if(!server.isLoaded(pos)&&!reach(server,pos))return false;
        cursor=next;
        --energy;
        if(server.getBlockEntity(pos) instanceof Crop crop){
            var dust=getItem(18);
            if(!dust.isEmpty()&&crop.fertilize(false)){dust.shrink(1);energy-=10;}
            for(int i=21;i<=24;i+=3){
                var stack=getItem(i);
                if(stack.getItem() instanceof ClassicCell c&&c.tend(stack,crop,false,true))energy-=10;
            }
        }
        return true;
    }
}
