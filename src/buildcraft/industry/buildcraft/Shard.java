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

import java.util.function.Consumer;
import net.minecraft.world.item.component.TooltipDisplay;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.transfer.*;
import net.neoforged.neoforge.transfer.fluid.*;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.neoforged.neoforge.transfer.access.ItemAccess;

/** One-way fragments returned when a fluid container breaks. Partial transfers preserve the remainder. */
public final class Shard extends Gear {
    Shard(Properties p){super("fragile_fluid_shard",p.stacksTo(1));}
    static void register(RegisterCapabilitiesEvent e){
        e.registerItem(Capabilities.Fluid.ITEM,(s,a)->new Handler(a),item("fragile_fluid_shard"));
    }
    public static ItemStack create(String liquid,int amount){
        if(amount<=0||amount>500||Transport.fluid(liquid).isEmpty())throw new IllegalArgumentException(liquid+" "+amount);
        var s=stack("fragile_fluid_shard");
        Stacks.update(s,t->{t.putString("BCFluid",liquid);t.putInt("BCAmount",amount);});
        Stacks.model(s,liquid);return s;
    }
    public static void add(List<ItemStack> into,String fluid,int amount){
        if(amount<=0||Transport.fluid(fluid).isEmpty())return;
        while(amount>0){into.add(create(fluid,Math.min(500,amount)));amount-=500;}
    }
    public static String fluid(ItemStack s){return Stacks.data(s).getStringOr("BCFluid","");}
    public static int volume(ItemStack s){return Math.clamp(Stacks.data(s).getIntOr("BCAmount",0),0,500);}
    @Override public Component getName(ItemStack stack){
        var key=fluid(stack);
        return Component.translatable(getDescriptionId(),key.isEmpty()?"":Component.translatable("fluid."+key.replace(':','.')));
    }
    @Override public void appendHoverText(ItemStack s,TooltipContext c,TooltipDisplay display,Consumer<Component> out,TooltipFlag flags){
        out.accept(Component.literal(volume(s)+" / 500 mB"));
    }
    @Override public InteractionResult useOn(UseOnContext ctx){
        Player player=ctx.getPlayer();
        if(player==null||ctx.getLevel().getCapability(Capabilities.Fluid.BLOCK,ctx.getClickedPos(),ctx.getClickedFace())==null)return InteractionResult.PASS;
        if(ctx.getLevel().isClientSide()||FluidUtil.interactWithFluidHandler(player,ctx.getHand(),ctx.getLevel(),ctx.getClickedPos(),ctx.getClickedFace(),null))
            return InteractionResult.SUCCESS;
        return InteractionResult.PASS;
    }
    private record Handler(ItemAccess access) implements ResourceHandler<FluidResource> {
        private ItemStack current(){
            var s=access.getResource().toStack();
            return s.getItem() instanceof Shard?s:ItemStack.EMPTY;
        }
        public int size(){return 1;}
        public long getAmountAsLong(int i){return volume(current());}
        public FluidResource getResource(int i){return Transport.fluid(fluid(current()));}
        public long getCapacityAsLong(int i,FluidResource resource){return 500;}
        public boolean isValid(int i,FluidResource resource){return false;}
        public int insert(int i,FluidResource resource,int n,TransactionContext tx){return 0;}
        public int extract(int i,FluidResource resource,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(resource,n);
            var held=current();
            if(n<=0||!resource.equals(Transport.fluid(fluid(held))))return 0;
            int volume=volume(held);
            if(volume<=0)return 0;
            if(n>=volume)return access.extract(access.getResource(),1,tx)==1?volume:0;
            var smaller=ItemResource.of(create(fluid(held),volume-n));
            return access.exchange(smaller,1,tx)==1?n:0;
        }
    }
}
