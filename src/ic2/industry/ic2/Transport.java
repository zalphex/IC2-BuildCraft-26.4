package industry.ic2;

import java.util.function.Predicate;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.transfer.*;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.*;
import net.neoforged.neoforge.transfer.transaction.*;

/** Both mods expose the 26.4 resource API. One journal per tank also covers cross-side simulations. */
public final class Transport {
    private Transport(){}
    public static void register(RegisterCapabilitiesEvent event,BlockEntityType<Machine> type,String namespace){
        event.registerBlockEntity(Capabilities.Fluid.BLOCK,type,Machine::fluidHandler);
        event.registerBlockEntity(Capabilities.Item.BLOCK,type,Machine::itemHandler);
        if(namespace.equals("ic2"))event.registerItem(Capabilities.Fluid.ITEM,(stack,access)->new ClassicCell.Handler(access),
            Stacks.ic("empty_cell"),Stacks.ic("water_cell"),Stacks.ic("lava_cell"),Stacks.ic("air_cell"));
        if(namespace.equals("ic2"))event.registerItem(Capabilities.Fluid.ITEM,(stack,access)->new Cell(access),Stacks.ic("fluid_cell"),Stacks.ic("jetpack"),Stacks.ic("cf_pack"),Stacks.ic("foam_sprayer"));
    }
    public static String id(FluidResource fluid){
        return fluid.isEmpty()?"":BuiltInRegistries.FLUID.getKey(fluid.getFluid()).toString();
    }
    public static FluidResource fluid(String type){
        if(type.isEmpty())return FluidResource.EMPTY;
        var id=Identifier.tryParse(type);
        return id==null?FluidResource.EMPTY:BuiltInRegistries.FLUID.getOptional(id).map(FluidResource::of).orElse(FluidResource.EMPTY);
    }
    public static ResourceHandler<ItemResource> items(ServerLevel level,BlockPos pos,Direction face) {
        return !level.isLoaded(pos)?null:level.getCapability(Capabilities.Item.BLOCK,pos,face);
    }
    public static ResourceHandler<FluidResource> fluids(ServerLevel level,BlockPos pos,Direction face) {
        return !level.isLoaded(pos)?null:level.getCapability(Capabilities.Fluid.BLOCK,pos,face);
    }
    /** Insert one slot's contents, optionally as an indivisible lot. The caller owns the source. */
    public static int insert(ResourceHandler<ItemResource> to,ItemStack stack,int limit,boolean whole){
        if(to==null||stack.isEmpty()||limit<=0||whole&&stack.getCount()<limit)return 0;
        try(var tx=Transaction.open(null)){
            int n=ResourceHandlerUtil.insertStacking(to,ItemResource.of(stack),Math.min(stack.getCount(),limit),tx);
            if(n<=0||whole&&n!=limit)return 0;
            tx.commit();return n;
        }
    }
    public static int moveItems(ResourceHandler<ItemResource> from,ResourceHandler<ItemResource> to,Predicate<ItemResource> filter,int count){
        return from==null||to==null||from==to||count<1?0:ResourceHandlerUtil.moveStacking(from,to,filter,count,null);
    }
    public static int moveFluid(ResourceHandler<FluidResource> from,ResourceHandler<FluidResource> to,Predicate<FluidResource> filter,int amount){
        return from==null||to==null||from==to||amount<1?0:ResourceHandlerUtil.move(from,to,filter,amount,null);
    }
    public static final class Items implements ResourceHandler<ItemResource> {
        private final Machine owner;
        private final Direction side;
        private final WorldlyContainerWrapper delegate;
        private final WorldlyContainerWrapper[] faces;
        private static final Direction[] DIRECTIONS=Direction.values();
        public Items(Machine owner,Direction side){
            this.owner=owner;this.side=side;
            // Every machine exposes a stable ordered list, with access permission selected per face.
            // A null side in WorldlyContainerWrapper would bypass both that list and extraction checks.
            delegate=new WorldlyContainerWrapper(owner,side==null?Direction.UP:side);
            if(side==null){
                faces=new WorldlyContainerWrapper[DIRECTIONS.length];
                for(var d:DIRECTIONS)faces[d.ordinal()]=d==Direction.UP?delegate:new WorldlyContainerWrapper(owner,d);
            }else faces=null;
        }
        private int index(int slot){return owner.getSlotsForFace(side==null?Direction.UP:side)[slot];}
        @Override public int size(){return delegate.size();}
        @Override public ItemResource getResource(int i){return delegate.getResource(i);}
        @Override public long getAmountAsLong(int i){return delegate.getAmountAsLong(i);}
        @Override public long getCapacityAsLong(int i,ItemResource resource){
            return Math.min(owner.slotLimit(index(i)),delegate.getCapacityAsLong(i,resource));
        }
        @Override public boolean isValid(int i,ItemResource resource){
            if(owner.isRemoved()||!delegate.isValid(i,resource))return false;
            var stack=resource.toStack();int slot=index(i);
            if(side!=null)return owner.canPlaceItemThroughFace(slot,stack,side);
            for(var d:DIRECTIONS)if(owner.canPlaceItemThroughFace(slot,stack,d))return true;
            return false;
        }
        @Override public int insert(int i,ItemResource resource,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(resource,n);
            if(owner.isRemoved())return 0;
            int room=owner.slotLimit(index(i))-delegate.getAmountAsInt(i);
            if(room<=0)return 0;
            int amount=Math.min(n,room);
            if(side!=null)return delegate.insert(i,resource,amount,tx);
            for(var face:faces){int accepted=face.insert(i,resource,amount,tx);if(accepted>0)return accepted;}
            return 0;
        }
        @Override public int extract(int i,ItemResource resource,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(resource,n);
            if(owner.isRemoved())return 0;
            if(side!=null)return delegate.extract(i,resource,n,tx);
            for(var face:faces){int taken=face.extract(i,resource,n,tx);if(taken>0)return taken;}
            return 0;
        }
    }
    public static final class Tanks implements ResourceHandler<FluidResource> {
        private final Machine owner;
        private final Direction side;
        public Tanks(Machine owner,Direction side){this.owner=owner;this.side=side;}
        @Override public int size(){return owner.tanks.size();}
        @Override public FluidResource getResource(int index){return fluid(owner.tank(index).fluid());}
        @Override public long getAmountAsLong(int index){return owner.tank(index).amount();}
        @Override public long getCapacityAsLong(int index,FluidResource resource){return owner.tank(index).capacity();}
        @Override public boolean isValid(int index,FluidResource resource){
            return resource.isComponentsPatchEmpty()&&owner.tank(index).accepts(id(resource));
        }
        @Override public int insert(int index,FluidResource resource,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(resource,n);
            if(n<=0||owner.isRemoved()||!owner.mayFill(index,side)||!isValid(index,resource))return 0;
            var t=owner.tank(index);
            if(t.space()<1)return 0;
            t.updateSnapshots(tx);return t.fill(id(resource),n,true);
        }
        @Override public int extract(int index,FluidResource resource,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(resource,n);
            if(n<=0||owner.isRemoved()||!owner.mayDrain(index,side)||!resource.equals(getResource(index)))return 0;
            var t=owner.tank(index);
            t.updateSnapshots(tx);return t.drain(n,true);
        }
    }
    static final class Cell extends ItemAccessResourceHandler<FluidResource> {
        Cell(ItemAccess access){super(access,1);}
        @Override protected FluidResource getResourceFrom(ItemResource r,int i){
            return FluidGear.container(r.toStack())?fluid(Stacks.fluid(r.toStack())):FluidResource.EMPTY;
        }
        @Override protected int getAmountFrom(ItemResource r,int i){return FluidGear.container(r.toStack())?Stacks.volume(r.toStack()):0;}
        @Override protected int getCapacity(int i,FluidResource f){return FluidGear.limit(itemAccess.getResource().toStack());}
        @Override public boolean isValid(int i,FluidResource f){
            return f.isComponentsPatchEmpty()&&FluidGear.accepts(itemAccess.getResource().toStack(),id(f));
        }
        @Override protected ItemResource update(ItemResource r,int i,FluidResource f,int n){
            ItemStack stack=r.toStack();Stacks.fillCell(stack,id(f),n);return ItemResource.of(stack);
        }
    }
}
