package industry.buildcraft;

import industry.ic2.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import static industry.buildcraft.BuildCraft.*;


/** Nine blueprint slots, fifteen inputs and nine output slots. */
public final class AdvancedTable extends LaserTable implements Craft.TemplateGrid {
    private final int[] required=new int[15];
    private Craft.Batch batch;
    private ItemStack preview=ItemStack.EMPTY;
    AdvancedTable(BlockPos p,BlockState s){super(p,s,24);ghostSlots(9);}
    @Override public boolean canPlaceItem(int slot,ItemStack stack){return slot>=0&&slot<15;}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack stack,Direction side){return slot>=15&&slot<24;}
    @Override public void template(int i,ItemStack s){super.template(i,s.isEmpty()?ItemStack.EMPTY:s.copyWithCount(1));}
    @Override public ItemStack panelItem(int i){return preview;}
    @Override public long target(){return batch==null?0:500*MJ;}
    private static boolean match(ItemStack pattern,ItemStack candidate){
        return !candidate.isEmpty()&&pattern.is(candidate.getItem())&&(pattern.getComponentsPatch().isEmpty()||ItemStack.isSameItemSameComponents(pattern,candidate));
    }
    @Override protected void updatePlan(ServerLevel w){
        batch=null;Arrays.fill(required,0);
        var grid=new ArrayList<ItemStack>(9);
        for(int i=0;i<9;i++)grid.add(ghost(i));
        var assumed=Craft.craft(w,3,3,grid,null);
        preview=assumed==null?ItemStack.EMPTY:assumed.result();
        if(assumed==null||!output(15,9,List.of(preview),false))return;
        for(int i=0;i<9;i++){
            var item=ghost(i);if(item.isEmpty())continue;
            int k=0;
            while(k<15&&(getItem(k).getCount()<=required[k]||!match(item,getItem(k))))k++;
            if(k==15)return;
            required[k]++;grid.set(i,getItem(k).copyWithCount(1));
        }
        var actual=Craft.craft(w,3,3,grid,assumed.recipe());
        if(actual!=null&&output(15,9,List.of(actual.result()),false))batch=actual;
    }
    @Override protected boolean complete(ServerLevel w){
        if(batch==null||!output(15,9,List.of(batch.result()),true))return false;
        for(int i=0;i<15;i++)if(required[i]>0)removeItem(i,required[i]);
        for(var rest:batch.remainder())if(!rest.isEmpty()&&!output(0,15,List.of(rest),true))Works.give(w,worldPosition,rest.copy(),null);
        return true;
    }
}
