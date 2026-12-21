package industry.ic2;

import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import net.minecraft.world.phys.BlockHitResult;

public final class Tools {
    private Tools(){}
    static InteractionResult upgrade(UseOnContext ctx){
        var level=ctx.getLevel();var p=ctx.getPlayer();var pos=ctx.getClickedPos();var kit=ctx.getItemInHand();
        if(!(level.getBlockEntity(pos) instanceof IndustrialMachine m)||p==null)return InteractionResult.PASS;
        String next=switch(m.id){case "mfe"->"mfsu";case "chargepad_mfe"->"chargepad_mfsu";default->null;};
        if(next==null)return InteractionResult.PASS;
        if(!p.mayUseItemAt(pos,ctx.getClickedFace(),kit))return InteractionResult.FAIL;
        if(level instanceof ServerLevel world){
            if(!world.mayInteract(p,pos))return InteractionResult.FAIL;
            var state=((BlockItem)Stacks.ic(next)).getBlock().defaultBlockState().setValue(BlockStateProperties.FACING,m.facing());
            var tag=m.saveWithoutMetadata(world.registryAccess());
            if(!world.setBlock(pos,state,Block.UPDATE_CLIENTS|Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS)
                    ||!(world.getBlockEntity(pos) instanceof IndustrialMachine result))return InteractionResult.FAIL;
            result.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(
                net.minecraft.util.ProblemReporter.DISCARDING,world.registryAccess(),tag));
            result.setChanged();
            world.updateNeighborsAt(pos,state.getBlock());
            kit.consume(1,p);
        }
        return InteractionResult.SUCCESS;
    }
    /** Face center selects its side, edge selects the adjacent side, corners select the reverse. */
    public static Direction hitSide(BlockHitResult hit){
        var face=hit.getDirection();var local=hit.getLocation();
        var pos=hit.getBlockPos();
        double x=local.x-pos.getX(),y=local.y-pos.getY(),z=local.z-pos.getZ();
        Direction a=face.getAxis()==Direction.Axis.X?part(z,Direction.NORTH,Direction.SOUTH):part(x,Direction.WEST,Direction.EAST);
        Direction b=face.getAxis()==Direction.Axis.Y?part(z,Direction.NORTH,Direction.SOUTH):part(y,Direction.DOWN,Direction.UP);
        if(a!=null&&b!=null)return face.getOpposite();
        return a!=null?a:b!=null?b:face;
    }
    private static boolean rotatable(Machine target,Direction desired){
        if(target instanceof LiquidPipe)return true;
        if(!(target instanceof IndustrialMachine)||target.facing()==desired)return false;
        var spec=MachineSpec.forBlock(target.id);
        return spec.canFace(desired)&&(spec.rotate()||target.id.equals("luminator_flat")&&target.getLevel()!=null
            &&FieldDevice.supported(target.getLevel(),target.getBlockPos(),desired));
    }
    public static int selectionMask(Machine machine,ItemStack held){
        if(machine instanceof LiquidPipe){
            if(held.is(Stacks.ic("wrench_new"))||held.is(Stacks.ic("crowbar"))||held.is(Stacks.ic("pump_lv"))||held.is(Stacks.ic("pump_mv")))return 63;
            return 0;
        }
        if(!held.is(Stacks.ic("wrench_new")))return 0;
        int mask=0;
        for(var face:Mining.SIDES)if(rotatable(machine,face))mask|=1<<face.ordinal();
        return mask;
    }
    static InteractionResult wrench(ItemStack tool,UseOnContext context){
        var world=context.getLevel();BlockPos pos=context.getClickedPos();var player=context.getPlayer();
        var state=world.getBlockState(pos);
        if(player==null||!(state.getBlock() instanceof MachineBlock b)||!b.industrial)return InteractionResult.PASS;
        if(!player.mayUseItemAt(pos,context.getClickedFace(),tool))return InteractionResult.FAIL;
        boolean electric=tool.is(Stacks.ic("electric_wrench")),precise=tool.is(Stacks.ic("wrench_new"));
        if(electric&&!player.isCreative()&&Charge.get(tool)<100)return InteractionResult.FAIL;
        if(!(world instanceof ServerLevel server))return InteractionResult.SUCCESS;
        if(!player.mayInteract(server,pos)||!(world.getBlockEntity(pos) instanceof Machine target))return InteractionResult.FAIL;
        if(target instanceof Trade trade&&!trade.canRemove(player))return InteractionResult.FAIL;
        var current=target.facing();var side=context.getClickedFace();var axis=side.getAxis();
        var desired=precise?hitSide(new BlockHitResult(context.getClickLocation(),side,pos,context.isInside())):
            Controls.alt(player)?((side.getAxisDirection()==Direction.AxisDirection.POSITIVE)!=player.isShiftKeyDown()?
                current.getClockWise(axis):current.getCounterClockWise(axis)):player.isShiftKeyDown()?side.getOpposite():side;
        boolean lamp=b.id.equals("luminator_flat");
        boolean rotate=rotatable(target,desired);
        if(rotate){
            world.setBlockAndUpdate(pos,state.setValue(BlockStateProperties.FACING,desired));
            EnergyGrid.invalidate(server,pos);target.setChanged();server.invalidateCapabilities(pos);
        }else if(!precise){
            if(lamp||b.id.equals("creative_generator")&&!player.isCreative()||electric&&!player.isCreative()&&Charge.get(tool)<1000)
                return InteractionResult.FAIL;
            if(NeoForge.EVENT_BUS.post(new BreakBlockEvent(server,pos,state,player)).isCanceled()||world.getBlockState(pos)!=state)
                return InteractionResult.FAIL;
            var result=new ItemStack(b.asItem());target.adjustDrop(result,true);
            if(!world.removeBlock(pos,false))return InteractionResult.FAIL;
            if(Balance.WRENCH_LOG.get())com.mojang.logging.LogUtils.getLogger().info(
                "IC2 wrench: {} ({}) removed {} at {} in {}",player.getName().getString(),player.getUUID(),b.id,pos,server.dimension().identifier());
            Block.popResource(world,pos,result);
        }
        if(!precise&&!player.isCreative()){
            int cost=rotate?1:10;
            if(electric)Charge.use(tool,cost*100);
            else tool.hurtAndBreak(cost,player,context.getHand());
        }
        FactorySounds.play(server,pos,"wrench");
        return InteractionResult.SUCCESS;
    }
    private static Direction part(double v,Direction low,Direction high){return v<=0.25?low:v>=0.75?high:null;}
}
