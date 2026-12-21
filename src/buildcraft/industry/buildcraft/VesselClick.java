package industry.buildcraft;

import industry.ic2.*;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/** A player can empty or refill a selected GUI tank even when automation can only use one side. */
record VesselClick(Reservoir store) implements ResourceHandler<FluidResource> {
    static void transfer(Station m,int slot,Player p,FactoryMenu menu){
        var cursor=p.hasInfiniteMaterials()?ItemAccess.forInfiniteMaterials(p,menu.getCarried()):ItemAccess.forPlayerCursor(p,menu);
        var item=cursor.getCapability(Capabilities.Fluid.ITEM);
        if(item==null)return;
        var source=m.tank(slot);
        var port=new VesselClick(source);
        int n=Transport.moveFluid(item,port,r->true,source.space());
        boolean empty=n>0;
        if(!empty)n=Transport.moveFluid(port,item,r->true,source.amount());
        if(n<=0)return;
        m.changed();m.sync();
        var sound=empty?net.minecraft.sounds.SoundEvents.BUCKET_EMPTY:net.minecraft.sounds.SoundEvents.BUCKET_FILL;
        p.level().playSound(null,m.getBlockPos(),sound,net.minecraft.sounds.SoundSource.BLOCKS,1,1);
    }
    public int size(){return 1;}
    public FluidResource getResource(int i){return Transport.fluid(store.fluid());}
    public long getAmountAsLong(int i){return store.amount();}
    public long getCapacityAsLong(int i,FluidResource resource){return store.capacity();}
    public boolean isValid(int i,FluidResource r){return i==0&&r.isComponentsPatchEmpty()&&store.accepts(Transport.id(r));}
    public int insert(int i,FluidResource r,int n,TransactionContext tx){
        if(!isValid(i,r)||n<=0)return 0;
        store.updateSnapshots(tx);return store.fill(Transport.id(r),n,true);
    }
    public int extract(int i,FluidResource r,int n,TransactionContext tx){
        if(i!=0||!r.equals(getResource(i))||n<=0)return 0;
        store.updateSnapshots(tx);return store.drain(n,true);
    }
}
