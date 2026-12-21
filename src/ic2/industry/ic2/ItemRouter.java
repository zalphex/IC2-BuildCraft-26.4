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

public final class ItemRouter extends IndustrialMachine {
    private static final Direction[] DIRECTIONS=Direction.values();
    private static final int[] NINE=range(0,9),ELEVEN=range(0,11),DOUBLE=range(18,66);
    private final ArrayList<Direction> priority=new ArrayList<>(5);
    private final boolean sorted,weighted,dual;
    private static int[] range(int a,int b){return java.util.stream.IntStream.range(a,b).toArray();}
    ItemRouter(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);
        sorted=id.equals("sorting_machine");weighted=id.equals("weighted_item_distributor");dual=id.equals("item_buffer");
        if(sorted)ghostSlots(42);
    }
    public List<Direction> priority(){return List.copyOf(priority);}
    public Direction fallback(){return DIRECTIONS[Math.clamp(mode,0,5)];}
    @Override public int[] getSlotsForFace(Direction side){return sorted?ELEVEN:dual?DOUBLE:NINE;}
    private boolean buffer(int slot){return dual?slot>=18&&slot<66:slot>=0&&slot<(sorted?11:9);}
    @Override public boolean canPlaceItem(int slot,ItemStack s){return buffer(slot)||!dual&&slot>=12&&super.canPlaceItem(slot,s)||dual&&slot>=12&&slot<14&&validUpgrade(s);}
    @Override public boolean canPlaceItemThroughFace(int slot,ItemStack stack,Direction side){
        return buffer(slot)&&(!dual||slot<42||side==null||side.getAxis().isVertical());
    }
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack stack,Direction side){
        if(!buffer(slot)||weighted)return false;
        if(!dual||slot<42||side==null||side.getAxis().isVertical())return true;
        for(int i=18;i<42;i++)if(!getItem(i).isEmpty())return false;
        return true;
    }
    @Override public int comparator(){
        int[] range=getSlotsForFace(Direction.UP);
        double total=0;
        for(int slot:range){
            var s=getItem(slot);if(!s.isEmpty())total+=s.getCount()/(double)s.getMaxStackSize();
        }
        return total==0?0:1+(int)(14*total/range.length);
    }
    @Override public void action(int event,Player p){
        if(weighted){
            if(event>=64&&event<64+priority.size())priority.remove(event-64);
            else {
                if(event<0||event/10>priority.size()||event%10>5)return;
                var dir=DIRECTIONS[event%10];
                if(dir==facing())return;
                priority.remove(dir);
                priority.add(Math.min(event/10,priority.size()),dir);
            }
        }else if(sorted&&event>=0&&event<6)mode=event;
        setChanged();
    }
    private boolean route(ServerLevel world) {
        boolean any=false;
        if(energy<20)return false;
        for(int slot=0;slot<11&&energy>=20;slot++){
            var stack=getItem(slot);
            if(stack.isEmpty())continue;
            boolean matches=false;
            for(int index=0;index<42;index++)if(Upgrade.same(ghost(index),stack)){matches=true;break;}
            for(var side:DIRECTIONS){
                if(stack.isEmpty()||energy<20)break;
                if((side==fallback())==matches)continue;
                int count=matches?0:1;
                if(matches)for(int i=0;i<7;i++){
                    var filter=ghost(side.ordinal()*7+i);
                    if(Upgrade.same(filter,stack)&&filter.getCount()<=stack.getCount()&&filter.getCount()<=energy/20){
                        count=filter.getCount();break;
                    }
                }
                if(count==0)continue;
                var inventory=Transport.items(world,worldPosition.relative(side),side.getOpposite());
                int n=Transport.insert(inventory,stack,count,true);
                if(n>0){stack.shrink(n);useEnergy(20*n);any=true;}
            }
        }
        return any;
    }
    @Override boolean perform(ServerLevel server){
        if(sorted)return route(server);
        if(!weighted||priority.isEmpty())return false;
        if(priority.remove(facing()))changed();
        boolean any=false;
        for(var side:priority) {
            var inventory=Transport.items(server,worldPosition.relative(side),side.getOpposite());
            if(inventory==null)continue;
            for(int i=0;i<9;i++){
                var stack=getItem(i);
                int n=Transport.insert(inventory,stack,stack.getCount(),false);
                if(n>0){stack.shrink(n);any=true;}
            }
        }
        return any;
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        priority.clear();
        int bits=in.getIntOr("Priority",0);
        for(int index=0;index<5;index++,bits>>>=3){
            int n=(bits&7)-1;
            if(n>=0&&n<DIRECTIONS.length&&!priority.contains(DIRECTIONS[n]))priority.add(DIRECTIONS[n]);
        }
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        int bits=0;for(int i=0;i<priority.size();i++)bits|=(priority.get(i).ordinal()+1)<<(i*3);
        out.putInt("Priority",bits);
    }
}
