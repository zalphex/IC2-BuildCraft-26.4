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


import java.util.stream.IntStream;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class Farm extends IndustrialMachine {
    public static final int BUFFER=18;
    private static final int[] HARVEST=IntStream.range(BUFFER,BUFFER+15).toArray();
    private static final int[] CARE=IntStream.concat(IntStream.range(BUFFER,BUFFER+7),IntStream.of(FLUID,EMPTY,CAN,FILLED)).toArray();
    private final boolean harvester;
    Farm(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);harvester=id.equals("crop_harvester");
    }
    @Override public int[] getSlotsForFace(Direction side){return harvester?HARVEST:CARE;}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack s,Direction face){
        return harvester?slot>=BUFFER&&slot<BUFFER+15:slot==EMPTY||slot==FILLED;
    }
    @Override public boolean canPlaceItem(int slot,ItemStack s){
        if(slot>=BUFFER)return harvester?slot<BUFFER+15:slot<BUFFER+7&&s.is(ic("fertilizer"));
        if(!harvester&&(slot==FLUID||slot==CAN))return Vessels.contains(s,tank(slot==FLUID?0:1)::accepts);
        return super.canPlaceItem(slot,s);
    }
    private boolean full(){
        for(int i=BUFFER;i<BUFFER+15;i++)if(getItem(i).isEmpty()||getItem(i).getCount()<getItem(i).getMaxStackSize())return false;
        return true;
    }
    private void feed(Crop c){
        for(int i=BUFFER;i<BUFFER+7;i++)if(!getItem(i).isEmpty()){
            if(c.fertilize(false)){getItem(i).shrink(1);energy-=10;}
            break;
        }
        int used=c.hydrate(tank(0).amount());
        if(used>0){energy-=10;tank(0).drain(used,true);}
        used=c.treat(tank(1).amount(),false);
        if(used>0){energy-=10;tank(1).drain(used,true);}
    }
    private void collect(Crop c){
        if(c.species()==null||full()||c.stage()!=c.species().optimal&&c.stage()!=c.species().maximum)return;
        var drops=c.harvest();if(drops==null)return;
        for(var item:drops){
            if(!output(BUFFER,15,List.of(item),true))Block.popResource(level,worldPosition,item);
            if(energy>=20)energy-=20;
        }
    }
    @Override boolean perform(ServerLevel server){
        if(!harvester){
            if(loadTank(FLUID,EMPTY,0)|loadTank(CAN,FILLED,1))active(server);
        }
        if(server.getGameTime()%10!=0||energy<(harvester?21:31))return false;
        cursor=(cursor+1)%243;
        var pos=worldPosition.offset(cursor%9-4,cursor/81-1,(cursor/9)%9-4);
        energy--;
        if(server.getBlockEntity(pos) instanceof Crop crop){
            if(harvester)collect(crop);else feed(crop);
        }else if(!harvester&&water()>0){
            var s=server.getBlockState(pos);
            if(s.is(Blocks.FARMLAND)){
                int h=s.getValue(BlockStateProperties.MOISTURE);
                int n=Math.min(7-h,water());
                if(n>0){
                    tank(0).drain(n,true);energy-=10;
                    server.setBlock(pos,s.setValue(BlockStateProperties.MOISTURE,h+n),2);
                }
            }
        }
        active(server);return false;
    }
}
