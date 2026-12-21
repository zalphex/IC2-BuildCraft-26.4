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

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.TooltipDisplay;
import java.util.function.Consumer;

public final class SurveyTool extends Gear {
    SurveyTool(String id,Properties p){super(id,id.equals("map_location")?p.stacksTo(16):p);}
    public static String kind(ItemStack stack){return Stacks.data(stack).getStringOr("LocationKind","");}
    public static List<BlockPos> route(ItemStack stack){
        return Arrays.stream(Stacks.data(stack).getLongArray("Route").orElseGet(()->new long[0])).mapToObj(BlockPos::of).toList();
    }
    public static Area bounds(ItemStack stack){return Stacks.data(stack).read("Region",Area.CODEC).orElse(null);}
    public static ItemStack survey(ItemStack empty,Level world,BlockPos pos,Direction side){
        if(!kind(empty).isEmpty())return ItemStack.EMPTY;
        var stack=empty.copyWithCount(1);var entity=world.getBlockEntity(pos);
        if(entity instanceof Marker marker&&marker.path){
            var route=marker.route();
            String type=route.size()>1&&route.getFirst().equals(route.getLast())?"path_repeating":"path";
            mark(stack,type,t->t.putLongArray("Route",route.stream().mapToLong(BlockPos::asLong).toArray()));
        }else if(entity instanceof Marker marker){
            mark(stack,"area",t->t.store("Region",Area.CODEC,marker.bounds()));
        }else mark(stack,"spot",t->{t.putLong("Point",pos.asLong());t.putString("Face",side.getSerializedName());});
        return stack;
    }
    static void mark(ItemStack stack,String kind,Consumer<CompoundTag> writer){
        Stacks.update(stack,t->{t.putString("LocationKind",kind);writer.accept(t);});
        Stacks.model(stack,kind);
        stack.set(DataComponents.MAX_STACK_SIZE,1);
    }
    public static void clear(ItemStack stack){
        for(String k:List.of("LocationKind","Route","Region","Point","Face","Zone","ZoneName"))
            Stacks.update(stack,t->t.remove(k));
        Stacks.model(stack,"");stack.set(DataComponents.MAX_STACK_SIZE,16);
    }
    @Override public InteractionResult onItemUseFirst(ItemStack held,UseOnContext ctx){
        var user=ctx.getPlayer();var w=ctx.getLevel();var p=ctx.getClickedPos();var face=ctx.getClickedFace();
        if(user==null||user.isSpectator())return InteractionResult.FAIL;
        if(name.equals("map_location")){
            if(!kind(held).isEmpty())return InteractionResult.FAIL;
            if(w instanceof ServerLevel){
                var out=survey(held,w,p,face);
                if(held.getCount()==1)user.setItemInHand(ctx.getHand(),out);
                else{held.shrink(1);user.getInventory().placeItemBackInInventory(out,net.minecraft.util.Prediction.SERVER_ONLY);}
            }
            return InteractionResult.SUCCESS;
        }
        if(!name.equals("volume_box"))return use(w,user,ctx.getHand());
        return InteractionResult.PASS;
    }
    @Override public InteractionResult useOn(UseOnContext ctx){
        if(!name.equals("volume_box"))return InteractionResult.PASS;
        var target=ctx.getClickedPos().relative(ctx.getClickedFace());
        var user=ctx.getPlayer();
        if(user==null||!user.mayUseItemAt(target,ctx.getClickedFace(),ctx.getItemInHand())||ctx.getLevel().isOutsideBuildHeight(target))return InteractionResult.FAIL;
        if(ctx.getLevel() instanceof ServerLevel w&&(!w.getWorldBorder().isWithinBounds(target)||Regions.get(w).add(target)==null))return InteractionResult.FAIL;
        return InteractionResult.SUCCESS;
    }
    @Override public InteractionResult use(Level world,Player player,InteractionHand hand){
        if(name.equals("map_location")){
            if(!player.isShiftKeyDown()||kind(player.getItemInHand(hand)).isEmpty())return InteractionResult.PASS;
            if(!world.isClientSide())clear(player.getItemInHand(hand));
            return InteractionResult.SUCCESS;
        }
        if(name.equals("volume_box")||!player.mayBuild()||player.isSpectator())return InteractionResult.PASS;
        if(world instanceof ServerLevel w){
            boolean install=name.equals("filler_planner");
            if(!install){
                var survey=Survey.get(w);var line=survey.aim(player.getEyePosition(),player.getLookAngle());
                if(line!=null&&(survey.connect(line.a(),line.b())||survey.connect(line.b(),line.a()))){
                    Milestones.grant(player,line.path()?"path_markers":"markers");return InteractionResult.SUCCESS;
                }
            }
            if(!Regions.get(w).interact(player,install))return InteractionResult.FAIL;
        }
        return InteractionResult.SUCCESS;
    }
    static boolean openPlan(Player player,Regions.Volume v){
        player.openMenu(new SimpleMenuProvider((id,bag,p)->new PlannerMenu(id,bag,v),stack("filler_planner").getHoverName()));return true;
    }
    @Override public void appendHoverText(ItemStack s,TooltipContext c,TooltipDisplay display,Consumer<Component> out,TooltipFlag flags){
        var type=kind(s);if(type.isEmpty())return;var data=Stacks.data(s);
        String text=switch(type){
            case "spot" -> "{"+BlockPos.of(data.getLongOr("Point",0)).toShortString()+", "+data.getStringOr("Face","")+"}";
            case "area" -> {var b=bounds(s);yield b==null?"":"{"+b.min().toShortString()+"} + {"+b.dimensions()+"}";}
            case "path","path_repeating" -> {
                var route=route(s);
                yield route.isEmpty()?"":"{"+route.getFirst().toShortString()+"}   +"+(route.size()-1)+(type.equals("path_repeating")?" ↻":"");
            }
            default -> data.getStringOr("ZoneName","");
        };
        if(!text.isEmpty())out.accept(Component.literal(text));
        out.accept(Component.translatable("legacy.buildcraft.buildcraft.item.nonclean.usage"));
    }
}
