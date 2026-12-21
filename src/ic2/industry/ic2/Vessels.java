package industry.ic2;

import java.util.function.Predicate;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** One container per operation. An incomplete transfer must stay in the input
 * slot, which is only possible when that slot held exactly one item. */
final class Vessels {
    record Move(String liquid,int amount,ItemStack result,boolean complete){}
    private Vessels(){}
    private static boolean fixed(ItemStack s){
        return FluidGear.container(s)||ClassicCell.vessel(s)||s.is(Items.BUCKET)||s.is(Items.WATER_BUCKET)||s.is(Items.LAVA_BUCKET)
            ||s.is(Items.MILK_BUCKET)||!FluidCatalog.vessel(s).isEmpty();
    }
    private static ResourceHandler<FluidResource> read(ItemStack s){
        return s.isEmpty()?null:ItemAccess.forStack(s.copyWithCount(1)).getCapability(Capabilities.Fluid.ITEM);
    }
    static boolean handles(ItemStack s){return !s.isEmpty()&&(fixed(s)||read(s)!=null);}
    static boolean contains(ItemStack s,Predicate<String> test){
        if(s.isEmpty())return false;
        if(fixed(s))return Stacks.volume(s)>0&&test.test(Stacks.fluid(s));
        var h=read(s);
        if(h!=null)for(int i=0;i<h.size();i++){
            var r=h.getResource(i);
            if(!r.isEmpty()&&r.isComponentsPatchEmpty()&&h.getAmountAsLong(i)>0&&test.test(Transport.id(r)))return true;
        }
        return false;
    }
    static boolean refillable(ItemStack s,String liquid){
        if(s.isEmpty())return false;
        if(s.is(Items.BUCKET))return true;
        if(s.getItem() instanceof ClassicCell c)return c.type.equals("empty_cell")&&(liquid.isEmpty()||ClassicCell.accepts(liquid));
        if(FluidGear.container(s)){
            int n=Stacks.volume(s);
            return n<FluidGear.limit(s)&&(liquid.isEmpty()||FluidGear.accepts(s,liquid)&&(n==0||liquid.equals(Stacks.fluid(s))));
        }
        if(fixed(s))return false;
        var h=read(s);
        if(h==null)return false;
        var type=Transport.fluid(liquid);
        for(int i=0;i<h.size();i++){
            var now=h.getResource(i);
            if(!type.isEmpty()&&(!h.isValid(i,type)||!now.isEmpty()&&!type.equals(now)))continue;
            if(h.getCapacityAsLong(i,type.isEmpty()?now:type)>h.getAmountAsLong(i))return true;
        }
        return false;
    }
    static Move drain(ItemStack s,Predicate<String> filter,int max){
        if(s.isEmpty()||max<=0)return null;
        if(!fixed(s))return exchange(s,filter,"",max);
        String liquid=Stacks.fluid(s);
        int n=Stacks.volume(s);
        if(n<=0||!filter.test(liquid))return null;
        if(n>max){
            if(!FluidGear.container(s)||s.getCount()>1)return null;
            return new Move(liquid,max,FluidGear.with(s,liquid,n-max),false);
        }
        ItemStack result=FluidGear.container(s)?FluidGear.with(s,liquid,0):Stacks.emptied(s);
        return result.isEmpty()?null:new Move(liquid,n,result,true);
    }
    static Move fill(ItemStack s,String liquid,int max){
        if(s.isEmpty()||liquid.isEmpty()||max<=0)return null;
        if(!fixed(s))return exchange(s,null,liquid,max);
        if(!refillable(s,liquid))return null;
        if(s.is(Items.BUCKET)||ClassicCell.vessel(s)){
            if(max<1000)return null;
            var result=Stacks.vessel(s,liquid);
            return result.isEmpty()?null:new Move(liquid,1000,result,true);
        }
        int held=Stacks.volume(s),free=FluidGear.limit(s)-held,take=Math.min(free,max);
        if(take<free&&s.getCount()>1)return null;
        return new Move(liquid,take,FluidGear.with(s,liquid,held+take),take==free);
    }
    /** NeoForge's actual transfer handler can replace the item type or consume
     * the container (e.g. BuildCraft's fragile shards). Work on an isolated
     * copy. Capture the proposed value and roll back every preview. */
    private static Move exchange(ItemStack stack,Predicate<String> filter,String liquid,int max){
        var slot=new SimpleContainer(stack.copyWithCount(1));
        var access=ItemAccess.forHandlerIndexStrict(VanillaContainerWrapper.ofUncached(slot),0);
        var h=access.getCapability(Capabilities.Fluid.ITEM);
        if(h==null)return null;
        boolean filling=filter==null;
        var supplied=filling?Transport.fluid(liquid):FluidResource.EMPTY;
        for(int i=0;i<h.size();i++){
            var r=filling?supplied:h.getResource(i);
            if(r.isEmpty()||!r.isComponentsPatchEmpty())continue;
            String name=Transport.id(r);
            if(!filling&&!filter.test(name))continue;
            // A pipe or hopper may be asking about a recipe from inside its own
            // transfer. Roll back only our preview, leaving its journal open.
            if(Transaction.getLifecycle()==Transaction.Lifecycle.CLOSING)return null;
            try(var tx=Transaction.open(Transaction.getCurrentOpenedTransaction())){
                int n=filling?h.insert(i,r,max,tx):h.extract(i,r,max,tx);
                if(n<=0||n>max)continue;
                var result=access.getResource().toStack();
                boolean done=result.isEmpty()||(filling?!refillable(result,name):!contains(result,f->true));
                if(!done&&stack.getCount()!=1)return null;
                return new Move(name,n,result,done);
            }
        }
        return null;
    }
}
