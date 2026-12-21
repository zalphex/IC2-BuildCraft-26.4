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

public final class CokeKiln extends IndustrialMachine {
    private static final int[] TOP={INPUT},FRONT={OUT};
    private final boolean main,hatch;
    private boolean formed;
    private int phase;
    CokeKiln(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);
        main=id.equals("coke_kiln");hatch=id.equals("coke_kiln_hatch");
        if(main){duration=1800;phase=Math.floorMod(pos.hashCode(),20);}
        else if(!hatch)addTank("fluidTank",64000,false,true,s->s.equals("ic2:creosote"));
    }
    public boolean formed(){return formed;}
    @Override public int[] getSlotsForFace(Direction side){return main?FRONT:hatch?TOP:NOTHING;}
    @Override public boolean mayDrain(int i,Direction side){return side==null||side==facing();}
    @Override public boolean canPlaceItemThroughFace(int slot,ItemStack s,Direction face){return face==facing()&&canPlaceItem(slot,s);}
    @Override public boolean canPlaceItem(int slot,ItemStack s){return slot==INPUT&&hatch;}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack s,Direction side){return main&&slot==OUT;}
    @Override protected boolean clock(ServerLevel world){return main;}
    private boolean check(ServerLevel world,BlockPos center){
        if(facing().getAxis().isVertical())return false;
        var bricks=((BlockItem)ic("refractory_bricks")).getBlock();
        for(var pos:BlockPos.betweenClosed(center.offset(-1,-1,-1),center.offset(1,1,1))){
            if(!world.isLoaded(pos))return false;
            if(pos.equals(worldPosition))continue;
            var state=world.getBlockState(pos);
            if(pos.getX()==center.getX()&&pos.getZ()==center.getZ()){
                if(pos.equals(center)){if(!state.isAir())return false;}
                else if(!Content.id(state).equals(pos.getY()<center.getY()?"coke_kiln_grate":"coke_kiln_hatch"))return false;
            }else if(!state.is(bricks))return false;
        }
        return true;
    }
    @Override boolean perform(ServerLevel server){
        if(++phase<20)return running();
        phase=0;
        var center=worldPosition.relative(facing().getOpposite());
        formed=check(server,center);
        if(!formed){progress=0;return false;}
        if(!(server.getBlockEntity(center.above()) instanceof CokeKiln top)||!(server.getBlockEntity(center.below()) instanceof CokeKiln grate))return false;
        var input=top.getItem(INPUT);
        if(input.isEmpty())return false;
        int kind=input.is(Items.COAL)?1:input.is(net.minecraft.tags.ItemTags.LOGS)||input.is(ic("rubber_wood"))?2:0;
        if(kind!=mode){mode=kind;progress=0;}
        if(kind==0)return false;
        int volume=kind==1?500:250;
        var drops=List.of(new ItemStack(kind==1?ic("coke"):Items.CHARCOAL));
        if(grate.tank(0).fill("ic2:creosote",volume,false)<volume||!output(OUT,1,drops,false))return false;
        progress+=20;
        if(progress>=duration){
            input.shrink(1);top.setChanged();
            output(OUT,1,drops,true);grate.tank(0).fill("ic2:creosote",volume,true);grate.setChanged();progress=0;
        }
        return true;
    }
}
