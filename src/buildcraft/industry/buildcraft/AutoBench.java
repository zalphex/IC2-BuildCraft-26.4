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

import net.minecraft.world.item.crafting.CraftingRecipe;

/** Blueprint slots are patterns. Material slots are shared proportionally to the number of uses of each part. */
public final class AutoBench extends Powered implements Craft.TemplateGrid {
    public static final int OUTPUT=9;
    private static final long PASSIVE=MJ/5,LOSS=2*MJ;
    private final ItemStack[] filter=new ItemStack[9];
    private final ArrayList<ItemStack> grid=new ArrayList<>(Collections.nCopies(9,ItemStack.EMPTY));
    private final int[] required=new int[9],consume=new int[9];
    private ItemStack preview=ItemStack.EMPTY;
    private CraftingRecipe recipe;
    private boolean refresh=true,ready;
    private Object lastManager;
    public AutoBench(BlockPos pos,BlockState s){
        super(pos,s,10,40*MJ);ghostSlots(9);Arrays.fill(filter,ItemStack.EMPTY);duration=(int)limit;
    }
    @Override public boolean fromRedstone(){return true;}
    @Override public void template(int index,ItemStack stack){super.template(index,stack.isEmpty()?stack:stack.copyWithCount(1));refresh=true;}
    @Override public void loadAdditional(ValueInput in){super.loadAdditional(in);refresh=true;}
    public ItemStack filter(int i){return filter[i];}
    @Override public ItemStack panelItem(int i){return i>=0&&i<9?filter(i):preview;}
    public boolean ready(){return ready;}
    private void pattern(ServerLevel world){
        refresh=false;lastManager=world.recipeAccess();
        for(int i=0;i<9;i++)grid.set(i,ghost(i));
        var input=Craft.craft(world,3,3,grid,null);
        recipe=input==null?null:input.recipe();preview=input==null?ItemStack.EMPTY:input.result();
        Arrays.fill(filter,ItemStack.EMPTY);
        if(input==null)return;
        List<ItemStack> unique=new ArrayList<>();
        int[] counts=new int[9],slots=new int[9];Arrays.fill(slots,1);
        for(var part:grid){
            if(part.isEmpty())continue;
            int k=0;
            while(k<unique.size()&&!ItemStack.isSameItemSameComponents(unique.get(k),part))k++;
            if(k==unique.size())unique.add(part);
            counts[k]++;
        }
        if(unique.isEmpty())return;
        for(int n=unique.size();n<9;n++){
            int least=Integer.MAX_VALUE,index=0;
            for(int i=0;i<unique.size();i++){
                int ratio=unique.get(i).getMaxStackSize()*slots[i]/counts[i];
                if(ratio<least){least=ratio;index=i;}
            }
            slots[index]++;
        }
        int k=0;
        for(int i=0;i<unique.size();i++)for(int j=0;j<slots[i];j++)filter[k++]=unique.get(i).copyWithCount(1);
    }
    @Override public boolean canPlaceItem(int slot,ItemStack s){
        if(slot<0||slot>=9)return false;
        if(refresh&&level instanceof ServerLevel w)pattern(w);
        return filter[slot].isEmpty()||ItemStack.isSameItemSameComponents(filter[slot],s);
    }
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack s,Direction face){return slot==OUTPUT;}
    private boolean allocate(){
        if(recipe==null||!output(OUTPUT,1,List.of(preview),false))return false;
        Arrays.fill(required,0);
        for(int i=0;i<9;i++){
            var part=ghost(i);consume[i]=-1;
            if(part.isEmpty())continue;
            for(int j=0;j<9;j++){
                var current=getItem(j);
                if(current.getCount()>required[j]&&ItemStack.isSameItemSameComponents(current,part)){
                    consume[i]=j;required[j]++;break;
                }
            }
            if(consume[i]<0)return false;
        }
        return true;
    }
    private void returnRemainder(ServerLevel world,ItemStack r){
        if(r.isEmpty())return;
        for(int j=0;j<9;j++)if(canPlaceItem(j,r)&&output(j,1,List.of(r),true))return;
        Mining.distribute(world,worldPosition,r.copy());
    }
    private boolean craft(ServerLevel w){
        for(int i=0;i<9;i++)grid.set(i,consume[i]<0?ItemStack.EMPTY:getItem(consume[i]).copyWithCount(1));
        var next=Craft.craft(w,3,3,grid,recipe);
        if(next==null||!output(OUTPUT,1,List.of(next.result()),true))return false;
        Milestones.grant(this,"lazy_crafting");
        for(int i=0;i<9;i++)if(required[i]>0)getItem(i).shrink(required[i]);
        for(var r:next.remainder())returnRemainder(w,r);
        return true;
    }
    @Override protected boolean work(ServerLevel w){
        if(refresh||lastManager!=w.recipeAccess())pattern(w);
        ready=allocate();
        if(ready){
            if(micro>=limit){
                if(craft(w))micro=allocate()?1:0;
            }else micro=Math.min(limit,micro+PASSIVE);
            active(w);
        }else if(micro>0){micro=Math.max(0,micro-LOSS);changed();}
        progress=(int)micro;
        return ready;
    }
    public static final class Buffer extends Station {
        Buffer(BlockPos p,BlockState s){super(p,s,9);ghostSlots(9);}
        @Override public void template(int i,ItemStack stack){super.template(i,stack.isEmpty()?stack:stack.copyWithCount(1));}
        @Override public boolean canPlaceItem(int i,ItemStack stack){return !ghost(i).isEmpty()&&ItemStack.isSameItemSameComponents(ghost(i),stack);}
        @Override public int slotLimit(int i){return ghost(i).isEmpty()&&getItem(i).isEmpty()?0:64;}
    }
}
