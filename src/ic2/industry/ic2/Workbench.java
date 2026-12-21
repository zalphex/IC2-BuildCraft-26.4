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

import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.Block;

public final class Workbench extends IndustrialMachine implements Craft.TemplateGrid {
    @Override public boolean acceptsTemplate(){return !manual&&!uu;}
    public static final int BUFFER=9,HAMMER=27,LEFT=28,CUTTER=29,RIGHT=30,CONTAINERS=18;
    private static final int[] TOOLS=java.util.stream.IntStream.range(BUFFER,31).toArray();
    private static final int[] AUTO=java.util.stream.IntStream.concat(java.util.stream.IntStream.range(0,10),
        java.util.stream.IntStream.range(CONTAINERS,CONTAINERS+9)).toArray();
    private static final Map<Integer,ItemStack> MATTER=new HashMap<>();
    static {
        for(var row:Content.rows(Workbench.class,"ic2-uu-crafting.tsv")){
            int mask=Integer.parseInt(row[0].replace("/",""),2);
            MATTER.putIfAbsent(mask,of(row[1],Integer.parseInt(row[2])));
        }
    }
    private final boolean manual,uu;
    private boolean rebalance=true;
    private RecipeMap map;
    private CraftingRecipe recipe;
    private ItemStack intended=ItemStack.EMPTY;
    private final List<ItemStack> pattern=new ArrayList<>(Collections.nCopies(9,ItemStack.EMPTY));
    Workbench(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);
        manual=id.equals("industrial_workbench");uu=id.equals("uu_assembly_bench");
        if(!manual)ghostSlots(9);
    }
    public static int assemblyRecipes(){return MATTER.size();}
    @Override public void placed(net.minecraft.world.entity.LivingEntity user,ItemStack item){
        if(manual&&!Stacks.flag(item,"ic2_placed")){
            setItem(HAMMER,new ItemStack(ic("forge_hammer")));setItem(CUTTER,new ItemStack(ic("cutter")));
        }
    }
    @Override public void adjustDrop(ItemStack item,boolean wrench){
        if(manual)Stacks.update(item,t->t.putBoolean("ic2_placed",true));
    }
    @Override public int slotLimit(int slot){return manual?slot==HAMMER||slot==CUTTER?1:64:super.slotLimit(slot);}
    @Override public int[] getSlotsForFace(Direction side){return manual?TOOLS:AUTO;}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack item,Direction side){
        if(manual)return false;
        return slot==OUT||slot>=CONTAINERS&&slot<CONTAINERS+9&&(side==null||side.getAxis().isVertical()||getItem(OUT).isEmpty());
    }
    @Override public boolean canPlaceItemThroughFace(int slot,ItemStack s,Direction face){return (!manual||slot>=BUFFER)&&canPlaceItem(slot,s);}
    @Override public boolean canPlaceItem(int slot,ItemStack s){
        if(s.isEmpty()||slot<0)return false;
        if(manual){
            if(slot<27)return true;
            if(slot==HAMMER)return s.is(ic("forge_hammer"));
            if(slot==CUTTER)return s.is(ic("cutter"));
            if(slot==LEFT||slot==RIGHT)return !(level instanceof ServerLevel server)||Craft.match(server,2,1,List.of(getItem(slot-1),s))!=null;
            return false;
        }
        if(slot>=9)return slot<CONTAINERS&&slot>=UPGRADE&&super.canPlaceItem(slot,s);
        if(ghost(slot).isEmpty())return false;
        if(!(level instanceof ServerLevel world))return true;
        prepare(world);
        if(uu)return !intended.isEmpty()&&s.is(ic("matter"));
        if(recipe==null)return false;
        var previous=pattern.set(slot,s);
        try{return recipe.matches(CraftingInput.of(3,3,pattern),world);}
        finally{pattern.set(slot,previous);}
    }
    @Override public void template(int i,ItemStack stack){
        if(uu&&!stack.isEmpty()&&!stack.is(ic("matter")))return;
        super.template(i,stack.isEmpty()?stack:stack.copyWithCount(1));
        map=null;rebalance=true;
    }
    @Override public void setChanged(){super.setChanged();rebalance=true;}
    private void prepare(ServerLevel world){
        if(map==world.recipeAccess().recipeMap())return;
        map=world.recipeAccess().recipeMap();
        int mask=0;
        for(int i=0;i<9;i++){
            pattern.set(i,ghost(i));mask=mask*2+(ghost(i).isEmpty()?0:1);
        }
        if(uu)intended=MATTER.getOrDefault(mask,ItemStack.EMPTY);
        else {
            recipe=Craft.match(world,3,3,pattern);
            intended=recipe==null?ItemStack.EMPTY:recipe.assemble(CraftingInput.of(3,3,pattern));
        }
    }
    private void balanceAuto(){
        var done=new boolean[9];
        for(int slot=0;slot<9;slot++){
            var stack=getItem(slot);
            if(done[slot]||stack.isEmpty()||!canPlaceItem(slot,stack))continue;
            int[] targets=new int[9];
            int size=0,count=0;
            for(int i=0;i<9;i++){
                var s=getItem(i);
                if(done[i]||!s.isEmpty()&&!ItemStack.isSameItemSameComponents(stack,s)||!canPlaceItem(i,stack))continue;
                targets[size++]=i;done[i]=true;count+=s.getCount();
            }
            for(int i=0;i<size;i++){
                int n=count/size+(i<count%size?1:0);
                if(getItem(targets[i]).getCount()!=n)setItem(targets[i],stack.copyWithCount(n));
            }
        }
        rebalance=false;
    }
    private Craft.Batch batch(ServerLevel world){
        if(intended.isEmpty())return null;
        for(int i=0;i<9;i++){
            if(!pattern.get(i).isEmpty()&&getItem(i).isEmpty())return null;
            if(uu&&pattern.get(i).isEmpty()!=getItem(i).isEmpty()||uu&&!getItem(i).isEmpty()&&!getItem(i).is(ic("matter")))return null;
        }
        if(uu)return new Craft.Batch(null,intended.copy(),Collections.nCopies(9,ItemStack.EMPTY));
        return Craft.craft(world,3,3,getItems().subList(0,9),recipe);
    }
    private void consume(Craft.Batch batch,int start,ServerLevel world){
        for(int i=0;i<batch.remainder().size();i++){
            var old=getItem(start+i);
            if(old.isEmpty())continue;
            old.shrink(1);
            var rest=batch.remainder().get(i);
            if(rest.isEmpty())continue;
            if(old.isEmpty()&&(manual||canPlaceItem(start+i,rest)))setItem(start+i,rest);
            else if(ItemStack.isSameItemSameComponents(old,rest)&&old.getCount()+rest.getCount()<=rest.getMaxStackSize())old.grow(rest.getCount());
            else if(!output(manual?BUFFER:CONTAINERS,manual?18:9,List.of(rest),true))Block.popResource(world,worldPosition,rest);
        }
        setChanged();
    }
    @Override protected boolean clock(ServerLevel world){return !manual;}
    @Override boolean perform(ServerLevel server){
        prepare(server);
        if(intended.isEmpty()){progress=0;return false;}
        if(rebalance)balanceAuto();
        if(energy<demand)return false;
        var batch=batch(server);
        if(batch==null||!output(OUT,1,List.of(batch.result()),false))return false;
        useEnergy(demand);
        if(++progress>=duration){
            progress=0;
            for(int i=0;i<operations&&batch!=null;i++){
                if(!output(OUT,1,List.of(batch.result()),true))break;
                consume(batch,0,server);
                if(i+1<operations)batch=batch(server);
            }
        }
        return true;
    }
    private Craft.Batch manual(ServerLevel world,int grid){
        return switch(grid){
            case 0->Craft.craft(world,3,3,getItems().subList(0,9),null);
            case 1->Craft.craft(world,2,1,getItems().subList(HAMMER,HAMMER+2),null);
            case 2->Craft.craft(world,2,1,getItems().subList(CUTTER,CUTTER+2),null);
            default->null;
        };
    }
    public ItemStack preview(int grid){
        if(!(level instanceof ServerLevel world))return ItemStack.EMPTY;
        if(!manual){prepare(world);return intended.copy();}
        var batch=manual(world,grid);
        return batch==null?ItemStack.EMPTY:batch.result();
    }
    public ItemStack craft(int grid){
        if(!manual||!(level instanceof ServerLevel world))return ItemStack.EMPTY;
        var batch=manual(world,grid);
        if(batch==null)return ItemStack.EMPTY;
        if(grid==0)refill();
        consume(batch,grid==0?0:grid==1?HAMMER:CUTTER,world);
        return batch.result();
    }
    private void refill(){
        for(int slot=BUFFER;slot<BUFFER+18;slot++){
            var from=getItem(slot);
            if(from.isEmpty())continue;
            while(!from.isEmpty()){
                ItemStack smallest=null;
                for(int i=0;i<9;i++){
                    var existing=getItem(i);
                    if(!ItemStack.isSameItemSameComponents(from,existing)||existing.getCount()>=existing.getMaxStackSize())continue;
                    if(smallest==null||existing.getCount()<smallest.getCount())smallest=existing;
                }
                if(smallest==null)break;
                smallest.grow(1);from.shrink(1);
            }
        }
        setChanged();
    }
    @Override public void action(int event,Player p){
        if(!manual){map=null;rebalance=true;return;}
        if(event==1)refill();
        if(event==0)for(int slot=0;slot<9;slot++){
            var s=getItem(slot);if(s.isEmpty())continue;
            if(output(BUFFER,18,List.of(s),true))setItem(slot,ItemStack.EMPTY);
            else if(p!=null)p.getInventory().add(s);
        }
        setChanged();
    }
}
