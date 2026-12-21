package industry.ic2;


import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import static industry.ic2.Stacks.*;

public final class FluidGear extends Equipment.ToolItem {
    public final String liquid;
    public final int capacity;
    private static final String FOAM="ic2:construction_foam";
    FluidGear(String id,Properties p){
        super(id,p.stacksTo(1));liquid=id.equals("jetpack")?"ic2:biogas":FOAM;
        capacity=switch(id){case "jetpack"->30000;case "cf_pack"->80000;default->8000;};
    }
    public static boolean container(ItemStack s){return s.getItem() instanceof FluidGear||s.getItem() instanceof FluidCell;}
    public static int limit(ItemStack s){return s.getItem() instanceof FluidGear item?item.capacity:s.getItem() instanceof FluidCell?1000:0;}
    public static boolean accepts(ItemStack s,String liquid){
        return s.getItem() instanceof FluidGear item?item.liquid.equals(liquid):s.getItem() instanceof FluidCell;
    }
    public static ItemStack with(ItemStack stack,String type,int amount){
        if(!accepts(stack,type)||amount<0||amount>limit(stack))return ItemStack.EMPTY;
        var copy=stack.copyWithCount(1);fillCell(copy,type,amount);return copy;
    }
    @Override public boolean isBarVisible(ItemStack s){return true;}
    @Override public int getBarWidth(ItemStack s){return Math.clamp(Math.round(13.0*volume(s)/capacity),0,13);}
    @Override public int getBarColor(ItemStack s){return liquid.equals(FOAM)?0xbcbebd:0x9ca747;}
    @Override public void appendHoverText(ItemStack s,TooltipContext c,TooltipDisplay display,Consumer<Component> out,TooltipFlag flags){
        out.accept(Component.translatable(liquid.replace("ic2:","fluid.ic2.")).append("  "+volume(s)+" / "+capacity+" mB"));
        if(id.equals("foam_sprayer"))out.accept(mode(s));
    }
    private static Component mode(ItemStack s){
        return Component.translatable(flag(s,"single")?"ic2.tooltip.mode.single":"ic2.tooltip.mode.normal");
    }
    @Override public InteractionResult use(Level world,Player player,InteractionHand hand){
        if(!id.equals("foam_sprayer"))return super.use(world,player,hand);
        var s=player.getItemInHand(hand);
        if(Controls.mode(player)){
            if(!world.isClientSide()){
                boolean single=!flag(s,"single");update(s,t->t.putBoolean("single",single));
                player.sendOverlayMessage(mode(s));
            }
            return InteractionResult.SUCCESS;
        }
        var hit=getPlayerPOVHitResult(world,player,ClipContext.Fluid.SOURCE_ONLY);
        if(hit.getType()==HitResult.Type.BLOCK&&world instanceof ServerLevel server&&player.mayInteract(server,hit.getBlockPos())){
            var cap=ItemAccess.forPlayerInteraction(player,hand).oneByOne().getCapability(Capabilities.Fluid.ITEM);
            if(cap!=null&&!FluidUtil.tryPickupFluid(cap,player,server,hit.getBlockPos(),hit.getDirection(),null).isEmpty())return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }
    @Override public InteractionResult useOn(UseOnContext ctx){
        var player=ctx.getPlayer();
        if(player==null||!id.equals("foam_sprayer"))return super.useOn(ctx);
        if(Controls.mode(player))return InteractionResult.PASS;
        if(!(ctx.getLevel() instanceof ServerLevel server))return InteractionResult.SUCCESS;
        var pack=player.getItemBySlot(EquipmentSlot.CHEST);var tool=ctx.getItemInHand();
        int reserve=pack.is(ic("cf_pack"))?volume(pack):0;
        int available=Math.min(flag(tool,"single")?1:10,reserve/100+volume(tool)/100);
        if(available==0)return InteractionResult.PASS;
        var direction=Direction.getApproximateNearest(player.getLookAngle()).getOpposite();
        int cost=spray(server,player,ctx.getClickedPos(),ctx.getClickedFace(),direction,available)*100;
        if(cost<=0)return InteractionResult.PASS;
        int used=Math.min(reserve,cost);
        if(used>0)fillCell(pack,FOAM,reserve-used);
        if(cost>used)fillCell(tool,FOAM,volume(tool)-cost+used);
        return InteractionResult.SUCCESS;
    }
    private static boolean wire(BlockState s){return s.getBlock() instanceof Conduit b&&b.cable;}
    public static int spray(ServerLevel w,Player p,BlockPos start,Direction clicked,Direction excluded,int max){
        var hit=w.getBlockState(start);boolean scaffold=hit.getBlock() instanceof Scaffold,cable=wire(hit);
        var queue=new ArrayDeque<BlockPos>();var targets=new LinkedHashSet<BlockPos>();
        queue.add(scaffold||cable?start:start.relative(clicked));
        while(!queue.isEmpty()&&targets.size()<max){
            BlockPos pos=queue.remove();
            if(targets.contains(pos)||!w.hasChunkAt(pos)||w.isOutsideBuildHeight(pos)||!w.getWorldBorder().isWithinBounds(pos))continue;
            var state=w.getBlockState(pos);
            if(scaffold?!(state.getBlock() instanceof Scaffold):cable?!wire(state):!state.canBeReplaced())continue;
            if(p!=null&&(!p.mayInteract(w,pos)||!p.mayUseItemAt(pos,clicked,p.getMainHandItem())))continue;
            targets.add(pos);
            for(var side:Direction.values())if(side!=excluded)queue.add(pos.relative(side));
        }
        int made=0;
        for(var pos:targets){
            var before=w.getBlockState(pos);
            if(cable){if(Foam.Covered.apply(w,pos))made++;continue;}
            if(before.getBlock() instanceof Scaffold frame){
                if(!w.setBlockAndUpdate(pos,Terrain.block(frame.iron?"reinforced_foam":"foam")))continue;
                if(!frame.iron)Block.dropResources(before,w,pos);
                else if(frame.reinforced)Block.popResource(w,pos,of("ic2:iron_fence"));
                made++;
            }else if(w.setBlockAndUpdate(pos,Terrain.block("foam")))made++;
        }
        return made;
    }
}
