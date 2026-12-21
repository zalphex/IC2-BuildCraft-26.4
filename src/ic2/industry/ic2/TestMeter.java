package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.phys.HitResult;
import static industry.ic2.Stacks.*;

/** Diagnostic item from IC2. No recipe or creative tab. Time acceleration is limited to game masters. */
public final class TestMeter extends Equipment.ToolItem {
    private static final String[] MODES={"Interfaces and Fields","Interfaces and Fields (liquid/entity)","Tile Data","Energy Net","Accelerate","Accelerate x100"};
    TestMeter(Properties props){super("debug_item",props.stacksTo(1));}
    public static int advance(ServerLevel world,BlockPos pos,int requested){
        var state=world.getBlockState(pos);
        var entity=world.getBlockEntity(pos);int n=0;
        if(entity!=null){
            var ticker=state.getTicker(world,entity.getType());if(ticker==null)return 0;
            return advanceEntity(world,pos,entity,entity.getType(),requested);
        }
        if(state.isRandomlyTicking())for(;n<requested&&world.getBlockState(pos)==state;n++)state.randomTick(world,pos,world.getRandom());
        return n;
    }
    private static <T extends BlockEntity> int advanceEntity(ServerLevel world,BlockPos pos,BlockEntity initial,BlockEntityType<T> type,int count){
        var ticker=world.getBlockState(pos).getTicker(world,type);
        if(ticker==null)return 0;
        int n=0;
        for(;n<count&&!initial.isRemoved()&&world.getBlockEntity(pos)==initial;n++){
            T current=type.getBlockEntity(world,pos);
            if(current==null)break;
            ticker.tick(world,pos,world.getBlockState(pos),current);
        }
        return n;
    }
    @Override public InteractionResult onItemUseFirst(ItemStack s,UseOnContext ctx){
        var p=ctx.getPlayer();if(p==null)return InteractionResult.PASS;
        if(!(ctx.getLevel() instanceof ServerLevel world))return InteractionResult.SUCCESS;
        int mode=Math.floorMod(data(s).getIntOr("mode",0),MODES.length);
        if(Controls.mode(p)){
            int next=(mode+1)%MODES.length;
            update(s,t->t.putInt("mode",next));
            p.sendOverlayMessage(Component.literal(MODES[next]));return InteractionResult.SUCCESS;
        }
        var pos=ctx.getClickedPos();
        if(mode==1){
            var hit=getPlayerPOVHitResult(world,p,ClipContext.Fluid.ANY);
            if(hit.getType()==HitResult.Type.BLOCK)pos=hit.getBlockPos();
        }
        if(!world.mayInteract(p,pos)||p.isSpectator())return InteractionResult.FAIL;
        var block=world.getBlockState(pos);var te=world.getBlockEntity(pos);
        if(te instanceof Trade trade&&!trade.manage(p))return InteractionResult.FAIL;
        StringBuilder text=new StringBuilder(block.toString()).append(" @ ").append(pos.toShortString());
        if(mode==0||mode==1){
            for(var object:new Object[]{block.getBlock(),te}){
                if(object==null)continue;
                var type=object.getClass();
                text.append("\n").append(type.getName()).append(" ").append(Arrays.toString(type.getInterfaces()));
                for(var field:type.getDeclaredFields())if(!java.lang.reflect.Modifier.isStatic(field.getModifiers())&&!field.isSynthetic())
                    text.append("\n").append(field.getType().getSimpleName()).append(" ").append(field.getName());
            }
        }else if(mode==2){
            if(te instanceof Machine m)text.append("\n").append(m.status().getString()).append(" ").append(m.facing())
                .append(" / ").append(m.running()).append(" / ").append(world.getBestNeighborSignal(pos));
            if(te!=null&&Trade.operator(p))text.append('\n').append(te.saveWithFullMetadata(world.registryAccess()));
        }else if(mode==3){
            text.append("\n").append(EnergyGrid.transmitted(world,pos)).append(" EU/t");
            if(te instanceof IndustrialMachine machine)text.append("\nIN ").append(machine.received()).append(" EU/t T").append(machine.tier())
                .append("\nOUT ").append(machine.sent()).append(" EU/t T").append(machine.outputTier())
                .append("\nRoute searches ").append(machine.networkRebuilds());
        }else{
            if(!Trade.operator(p)||!p.mayUseItemAt(pos,ctx.getClickedFace(),s))return InteractionResult.FAIL;
            text.append("\n").append(advance(world,pos,mode==4?1000:100000)).append(" ticks");
        }
        p.sendSystemMessage(Component.literal(text.substring(0,Math.min(text.length(),4096))));
        return InteractionResult.SUCCESS;
    }
}
