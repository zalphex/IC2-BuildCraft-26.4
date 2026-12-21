package industry.ic2;


import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import static industry.ic2.Stacks.*;

final class Painter extends Equipment.ToolItem {
    final DyeColor tint;
    Painter(String name,Properties props){
        super(name,props.durability(32).setNoCombineRepair());
        tint=DyeColor.byName(name.substring(0,name.length()-8),DyeColor.BLACK);
    }
    private BlockState result(BlockState before,Level w,BlockPos pos){
        var b=before.getBlock();
        if(b instanceof Obscuration.Wall)return before.setValue(Obscuration.Wall.COLOR,tint.getId());
        if(b instanceof Obscuration.Coating)return Terrain.block("covered_cable").getBlock().withPropertiesOf(before).setValue(Foam.Covered.SKIN,tint.getId());
        if(b instanceof Foam.Covered&&before.getValue(Foam.Covered.SKIN)!=Foam.Covered.SOFT)
            return before.setValue(Foam.Covered.SKIN,tint.getId());
        if(b instanceof Conduit wire&&wire.cable&&wire.wire.paint())
            return wire.connections(before.setValue(Conduit.COLOR,tint),w,pos);
        var key=BuiltInRegistries.BLOCK.getKey(b);
        if(key.getNamespace().equals("ic2")&&key.getPath().endsWith("_wall"))return Terrain.block(tint.getName()+"_wall");
        if(!key.getNamespace().equals("minecraft")||before.hasBlockEntity())return before;
        String suffix=key.getPath();
        if(suffix.equals("glass"))suffix="stained_glass";
        else if(suffix.equals("glass_pane"))suffix="stained_glass_pane";
        else for(var old:DyeColor.values()){
            String prefix=old.getName()+"_";
            if(suffix.startsWith(prefix)){suffix=suffix.substring(prefix.length());break;}
        }
        switch(suffix){
            case "stained_glass","stained_glass_pane","wool","carpet","terracotta","glazed_terracotta","concrete","concrete_powder","candle":break;
            default:return before;
        }
        return BuiltInRegistries.BLOCK.getOptional(Identifier.parse("minecraft:"+tint.getName()+"_"+suffix))
            .map(target->target.withPropertiesOf(before)).orElse(before);
    }
    @Override public InteractionResult onItemUseFirst(ItemStack s,UseOnContext ctx){
        var p=ctx.getPlayer();if(p==null||Controls.mode(p))return InteractionResult.PASS;
        var pos=ctx.getClickedPos();var world=ctx.getLevel();
        var state=world.getBlockState(pos);var replacement=result(state,world,pos);
        if(replacement==state)return InteractionResult.PASS;
        if(world instanceof ServerLevel server){
            if(!p.mayInteract(server,pos)||!p.mayUseItemAt(pos,ctx.getClickedFace(),s)||!world.setBlockAndUpdate(pos,replacement))return InteractionResult.FAIL;
            if(state.getBlock() instanceof Conduit)EnergyGrid.invalidate(server,pos);
            consume(s,p,ctx.getHand());FactorySounds.play(server,pos,"painter");
        }
        return InteractionResult.SUCCESS;
    }
    @Override public InteractionResult interactLivingEntity(ItemStack s,Player p,LivingEntity entity,InteractionHand hand){
        if(!(entity instanceof Sheep sheep)||sheep.getColor()==tint)return InteractionResult.PASS;
        if(!p.level().isClientSide()){sheep.setColor(tint);consume(s,p,hand);}
        return InteractionResult.SUCCESS;
    }
    void consume(ItemStack stack,Player p,InteractionHand hand){
        if(p.hasInfiniteMaterials())return;
        if(stack.getDamageValue()+1<stack.getMaxDamage()){stack.hurtAndBreak(1,p,hand);return;}
        if(flag(stack,"autoRefill")){
            var inv=p.getInventory();
            for(int i=0;i<inv.getContainerSize();i++){
                var material=inv.getItem(i);
                if(material.is(item("minecraft:"+tint.getName()+"_dye"))||matches(material,"#c:dyes/"+tint.getName())){
                    material.shrink(1);stack.setDamageValue(0);inv.setChanged();return;
                }
            }
        }
        p.setItemInHand(hand,new ItemStack(ic("painter")));
    }
    @Override public InteractionResult use(Level world,Player user,InteractionHand hand){
        if(!Controls.mode(user))return InteractionResult.PASS;
        if(!world.isClientSide()){
            var stack=user.getItemInHand(hand);boolean enabled=!flag(stack,"autoRefill");
            update(stack,t->t.putBoolean("autoRefill",enabled));
            user.sendOverlayMessage(Component.translatableWithFallback("ic2.painter."+enabled,enabled?"Auto-refill enabled":"Auto-refill disabled"));
        }
        return InteractionResult.SUCCESS;
    }
}
