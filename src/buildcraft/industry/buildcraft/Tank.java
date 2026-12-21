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

import net.neoforged.neoforge.transfer.*;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.*;

/** A column supports one fluid. Fill from the bottom for liquids and from the top for gases. */
public final class Tank extends Station {
    private List<Tank> column;
    private boolean balance;
    private int comparator=-1;
    private final Column handler=new Column();
    public Tank(BlockPos pos,BlockState s){super(pos,s,0);addTank("tank",16000,true,true,f->true);}
    public static boolean gaseous(String liquid){
        var spec=FluidCatalog.spec(liquid);
        if(spec!=null)return spec.gas();
        var fluid=Transport.fluid(liquid);
        return !fluid.isEmpty()&&fluid.getFluid().defaultFluidState().is(net.neoforged.neoforge.common.Tags.Fluids.LIGHTER_THAN_AIR);
    }
    private void invalidate(){
        if(column!=null)for(var tile:column)tile.column=null;
        column=null;
    }
    @Override public void neighbor(Block b){
        if(b==null||b==getBlockState().getBlock()||b==Blocks.AIR){invalidate();balance=true;}
    }
    @Override public void setRemoved(){invalidate();super.setRemoved();}
    @Override public void onLoad(){
        super.onLoad();
        if(level!=null&&!level.isClientSide()){invalidate();balance=true;}
    }
    public List<Tank> column(){
        if(column!=null)return column;
        if(level==null||isRemoved())return List.of(this);
        var list=new ArrayDeque<Tank>();list.add(this);
        for(var d:List.of(Direction.DOWN,Direction.UP)){
            for(BlockPos p=worldPosition.relative(d);level.isLoaded(p)&&level.getBlockEntity(p) instanceof Tank t&&!t.isRemoved();p=p.relative(d)){
                if(d==Direction.DOWN)list.addFirst(t);else list.addLast(t);
            }
        }
        var result=List.copyOf(list);
        for(var tank:result)tank.column=result;
        return result;
    }
    private String common(){
        String first="";
        for(var tile:column()){
            String other=tile.tank(0).fluid();if(other.isEmpty())continue;
            if(first.isEmpty())first=other;else if(!first.equals(other))return null;
        }
        return first;
    }
    public int amount(){
        int total=0;for(var tile:column())total+=tile.tank(0).amount();return total;
    }
    @Override public int capacity(){return column().size()*16000;}
    private void settle(){
        var values=column();String type=common();
        if(type==null||type.isEmpty())return;
        if(gaseous(type))values=values.reversed();
        int dest=0;
        for(int i=0;i<values.size();i++){
            var tile=values.get(i);
            var from=tile.tank(0);
            while(dest<values.size()&&values.get(dest).tank(0).space()==0)dest++;
            while(from.amount()>0&&dest<i){
                var to=values.get(dest).tank(0);
                if(from.move(to,from.amount())==0)break;
                if(to.space()==0)dest++;
            }
        }
    }
    @Override public ResourceHandler<FluidResource> fluidHandler(Direction face){return handler;}
    @Override public int comparator(){int n=tank(0).amount();return n>0?1+n*14/16000:0;}
    @Override public boolean interactFluid(Player player,InteractionHand hand,ItemStack stack,Direction side){
        boolean filling=Stacks.volume(stack)>0;
        try(var tx=Transaction.open(null)){
            var liquid=filling?Transport.fluid(Stacks.fluid(stack)):handler.getResource(0);
            if(liquid.isEmpty())return false;
            ItemStack out=filling?Stacks.emptied(stack):Stacks.vessel(stack,Transport.id(liquid));
            if(out.isEmpty())return false;
            int n=filling?Stacks.volume(stack):1000;
            if((filling?handler.insert(0,liquid,n,tx):handler.extract(0,liquid,n,tx))!=n)return false;
            tx.commit();
            player.setItemInHand(hand,ItemUtils.createFilledResult(stack,player,out));
            if(filling)Milestones.grant(player,"fluid_storage");
            return true;
        }
    }
    @Override protected boolean work(ServerLevel w){
        if(balance){
            balance=false;
            var state=getBlockState();boolean join=w.getBlockState(worldPosition.below()).is(state.getBlock());
            if(join!=state.getValue(StationBlock.JOINED))w.setBlock(worldPosition,state.setValue(StationBlock.JOINED,join),2);
            settle();
        }
        int value=comparator();
        if(value!=comparator){comparator=value;setChanged();if(value==15)Milestones.full(this);}
        if(fluidChanged(w,Settings.updateFactor()))sync();
        return false;
    }
    private final class Column implements ResourceHandler<FluidResource> {
        @Override public int size(){return 1;}
        @Override public FluidResource getResource(int i){
            var type=common();
            if(type==null)for(var t:column().reversed())if(t.tank(0).amount()>0)return Transport.fluid(t.tank(0).fluid());
            return type==null?FluidResource.EMPTY:Transport.fluid(type);
        }
        @Override public long getAmountAsLong(int i){
            String liquid=Transport.id(getResource(i));long amount=0;
            for(var tile:column())amount+=tile.tank(0).available(liquid);
            return amount;
        }
        @Override public long getCapacityAsLong(int i,FluidResource resource){return capacity();}
        @Override public boolean isValid(int i,FluidResource resource){
            if(isRemoved()||resource.isEmpty()||!resource.isComponentsPatchEmpty())return false;
            String present=common();
            return present!=null&&(present.isEmpty()||present.equals(Transport.id(resource)));
        }
        @Override public int insert(int i,FluidResource resource,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(resource,n);
            if(n==0||!isValid(i,resource))return 0;
            String liquid=Transport.id(resource);int amount=0;
            var values=column();
            if(gaseous(liquid))values=values.reversed();
            for(var tile:values){
                var t=tile.tank(0);if(t.space()<=0)continue;
                t.updateSnapshots(tx);amount+=t.fill(liquid,n-amount,true);
                if(amount==n)break;
            }
            return amount;
        }
        @Override public int extract(int i,FluidResource resource,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(resource,n);
            if(n==0||isRemoved()||!resource.equals(getResource(i)))return 0;
            String liquid=Transport.id(resource);int amount=0;
            var values=column();
            if(!gaseous(liquid))values=values.reversed();
            for(var tile:values){
                var t=tile.tank(0);if(!t.is(liquid))continue;
                t.updateSnapshots(tx);amount+=t.drain(n-amount,true);
                if(amount==n)break;
            }
            return amount;
        }
    }
}
