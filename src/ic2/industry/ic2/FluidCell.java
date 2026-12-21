package industry.ic2;

import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;

/** A stack can be emptied into a tank one unit at a time without discarding partially filled cells. */
public final class FluidCell extends Equipment.ToolItem {
    FluidCell(Properties p){super("fluid_cell",p);}
    @Override public ItemStackTemplate getCraftingRemainder(ItemInstance s){
        return Stacks.data(s).getIntOr("ic2_amount",0)>0?new ItemStackTemplate(this):null;
    }
    public static boolean exchange(Player player,InteractionHand hand,Level level,BlockPos pos,Direction face){
        var stack=player.getItemInHand(hand);
        int requested=Stacks.volume(stack)>0?stack.getCount():1;
        if(player.hasInfiniteMaterials())requested=1;
        boolean any=false;
        for(int i=0;i<requested;i++){
            ItemStack current=player.getItemInHand(hand);
            if(!FluidGear.container(current)&&!ClassicCell.vessel(current))break;
            if(!FluidUtil.interactWithFluidHandler(player,hand,level,pos,face,null))break;
            any=true;
        }
        return any;
    }
    @Override public InteractionResult useOn(UseOnContext ctx){
        var player=ctx.getPlayer();var level=ctx.getLevel();
        if(player==null||level.getCapability(Capabilities.Fluid.BLOCK,ctx.getClickedPos(),ctx.getClickedFace())==null)
            return InteractionResult.PASS;
        if(level.isClientSide()||exchange(player,ctx.getHand(),level,ctx.getClickedPos(),ctx.getClickedFace()))return InteractionResult.SUCCESS;
        return InteractionResult.PASS;
    }
    @Override public InteractionResult use(Level level,Player player,InteractionHand hand) {
        var stack=player.getItemInHand(hand);
        boolean empty=Stacks.volume(stack)==0;
        var hit=getPlayerPOVHitResult(level,player,empty?ClipContext.Fluid.SOURCE_ONLY:ClipContext.Fluid.NONE);
        if(hit.getType()!=HitResult.Type.BLOCK)return InteractionResult.PASS;
        var pos=hit.getBlockPos();var face=hit.getDirection();var target=pos.relative(face);
        if(!(level instanceof ServerLevel server))return InteractionResult.SUCCESS;
        if(!player.mayInteract(server,pos)||!player.mayUseItemAt(target,face,stack))return InteractionResult.FAIL;
        var access=ItemAccess.forPlayerInteraction(player,hand).oneByOne();
        var fluid=access.getCapability(Capabilities.Fluid.ITEM);
        if(fluid==null)return InteractionResult.PASS;
        if(empty){
            if(!FluidUtil.tryPickupFluid(fluid,player,level,pos,face,null).isEmpty())return InteractionResult.SUCCESS;
        }else if(!FluidUtil.tryPlaceFluid(fluid,player,level,pos,true,null).isEmpty()
            ||!FluidUtil.tryPlaceFluid(fluid,player,level,target,true,null).isEmpty())return InteractionResult.SUCCESS;
        return InteractionResult.PASS;
    }
}
