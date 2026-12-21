package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.tags.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.block.*;
import net.neoforged.neoforge.common.*;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.entity.player.*;
import static industry.ic2.Stacks.*;

public final class PowerTools {
    private static final EquipmentSlot[] PARTS={EquipmentSlot.FEET,EquipmentSlot.LEGS,EquipmentSlot.CHEST,EquipmentSlot.HEAD};
    static void register(){
        NeoForge.EVENT_BUS.addListener(PowerTools::speed);
        NeoForge.EVENT_BUS.addListener(PowerTools::attributes);
        NeoForge.EVENT_BUS.addListener(PowerTools::shear);
        NeoForge.EVENT_BUS.addListener(PowerTools::begin);
    }
    private PowerTools(){}
    public static boolean active(ItemStack blade){return flag(blade,"active");}
    private static void blade(ItemStack blade,boolean active){
        update(blade,t->t.putBoolean("active",active));Stacks.active(blade,active);
    }
    private static void drain(ItemStack blade,int amount,LivingEntity owner){
        if(!Charge.use(blade,amount,owner))blade(blade,false);
    }
    static void tick(String id,ItemStack s,ServerLevel world,Entity wearer){
        if(id.equals("iridium_drill")){
            if(s.getTagEnchantments().isEmpty())iridium(world,s,false);
        }else if(id.equals("nano_saber")&&wearer instanceof Player p&&active(s)&&p.tickCount%16==0){
            boolean hotbar=false;
            for(int i=0;i<9;i++)if(p.getInventory().getItem(i)==s){hotbar=true;break;}
            if(hotbar)drain(s,64,p);else if(p.tickCount%64==0)drain(s,16,p);
        }
    }
    private static void attributes(ItemAttributeModifierEvent e){
        ItemStack s=e.getItemStack();
        if(!(s.getItem() instanceof Equipment.Cell c))return;
        int damage;
        if(c.id.equals("chainsaw")){
            if(Charge.get(s)<100){
                e.removeAllModifiersFor(Attributes.ATTACK_DAMAGE);e.removeAllModifiersFor(Attributes.ATTACK_SPEED);
                return;
            }
            damage=9;
        }else if(c.id.equals("nano_saber"))damage=active(s)&&Charge.get(s)>=400?20:4;
        else return;
        e.replaceModifier(Attributes.ATTACK_DAMAGE,new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID,damage,AttributeModifier.Operation.ADD_VALUE),EquipmentSlotGroup.MAINHAND);
        e.replaceModifier(Attributes.ATTACK_SPEED,new AttributeModifier(Item.BASE_ATTACK_SPEED_ID,-3,AttributeModifier.Operation.ADD_VALUE),EquipmentSlotGroup.MAINHAND);
    }
    private static void speed(PlayerEvent.BreakSpeed e){
        var p=e.getEntity();var s=p.getMainHandItem();
        if(!(s.getItem() instanceof Equipment.Cell c)||!c.id.endsWith("drill"))return;
        float multiplier=p.onGround()?1:5;
        if(p.isEyeInFluid(FluidTags.WATER)&&p.getAttributeValue(Attributes.SUBMERGED_MINING_SPEED)<1)multiplier*=5;
        e.setNewSpeed(e.getNewSpeed()*multiplier);
    }
    private static void begin(PlayerInteractEvent.LeftClickBlock e){
        if(e.getAction()!=PlayerInteractEvent.LeftClickBlock.Action.START||!(e.getLevel() instanceof ServerLevel world))return;
        var p=e.getEntity();var s=p.getMainHandItem();
        if(!(s.getItem() instanceof Equipment.Cell c))return;
        if(c.id.equals("nano_saber")&&active(s))drain(s,80,p);
        else if(c.id.endsWith("drill")&&Charge.get(s)>=c.spec.cost()){
            var state=world.getBlockState(e.getPos());
            FactorySounds.play(world,e.getPos(),state.is(BlockTags.MINEABLE_WITH_SHOVEL)?"drillsoft":"drillhard");
        }else if(c.id.equals("chainsaw")&&Charge.get(s)>=100)FactorySounds.play(world,e.getPos(),world.getRandom().nextBoolean()?"chainsawuseone":"chainsawusetwo");
    }
    private static void shear(PlayerInteractEvent.EntityInteract e){
        if(!e.getItemStack().is(ic("chainsaw"))||e.getEntity().isSpectator()||!(e.getTarget() instanceof IShearable target))return;
        var stack=e.getItemStack();var pos=e.getTarget().blockPosition();
        var p=e.getEntity();var world=e.getLevel();
        if(flag(stack,"disableShear")||!target.isShearable(p,stack,world,pos))return;
        if(world instanceof ServerLevel server){
            if(!Charge.use(stack,100,p))return;
            for(var drop:target.onSheared(p,stack,world,pos))target.spawnShearedDrop(server,pos,drop);
            FactorySounds.play(server,pos,"chainsawuseone");
        }
        e.setCanceled(true);e.setCancellationResult(InteractionResult.SUCCESS);
    }
    public static void iridium(ServerLevel world,ItemStack tool,boolean silk){
        var r=world.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        EnchantmentHelper.updateEnchantments(tool,m->{
            m.set(r.getOrThrow(Enchantments.FORTUNE),3);
            m.set(r.getOrThrow(Enchantments.SILK_TOUCH),silk?1:0);
        });
    }
    static boolean silk(ServerLevel level,ItemStack s){
        return EnchantmentHelper.getItemEnchantmentLevel(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH),s)>0;
    }
    static InteractionResult use(String name,ItemStack tool,Player p,InteractionHand hand){
        if(name.equals("nano_saber")){
            if(p.level() instanceof ServerLevel level){
                if(active(tool))blade(tool,false);
                else if(Charge.get(tool)>=16){blade(tool,true);FactorySounds.play(level,p.blockPosition(),"nanosabrepowerup");}
                else {Charge.fromArmor(tool,p);return InteractionResult.PASS;}
            }
            return InteractionResult.SUCCESS;
        }
        if(!Controls.mode(p)||!name.equals("chainsaw")&&!name.equals("iridium_drill"))return InteractionResult.PASS;
        if(p.level() instanceof ServerLevel level){
            boolean saw=name.equals("chainsaw");
            boolean changed=!(saw?flag(tool,"disableShear"):silk(level,tool));
            if(saw)update(tool,t->t.putBoolean("disableShear",changed));
            else iridium(level,tool,changed);
            p.sendOverlayMessage(Component.translatable("ic2.tooltip.mode",Component.translatable("ic2.tooltip.mode."+
                (!changed?"normal":saw?"noShear":"silkTouch"))));
        }
        return InteractionResult.SUCCESS;
    }
    static InteractionResult hoe(UseOnContext ctx){
        var world=ctx.getLevel();var p=ctx.getPlayer();var pos=ctx.getClickedPos();var s=ctx.getItemInHand();
        if(p==null||!p.mayUseItemAt(pos,ctx.getClickedFace(),s)||ctx.getClickedFace()==Direction.DOWN||
                !world.isEmptyBlock(pos.above())||Charge.get(s)<50)return InteractionResult.PASS;
        var state=world.getBlockState(pos);
        if(!state.is(Blocks.GRASS_BLOCK)&&!state.is(Blocks.MYCELIUM)&&!state.is(BlockTags.DIRT))return InteractionResult.PASS;
        if(world instanceof ServerLevel server&&world.setBlockAndUpdate(pos,Blocks.FARMLAND.defaultBlockState())){
            server.playSound(null,pos,SoundEvents.HOE_TILL,SoundSource.BLOCKS,1,.8F);
            Charge.use(s,50,p);
        }
        return InteractionResult.SUCCESS;
    }
    static void hit(String name,ItemStack tool,LivingEntity victim,LivingEntity attacker){
        if(!(attacker.level() instanceof ServerLevel level))return;
        if(name.equals("chainsaw"))Charge.use(tool,100,attacker);
        if(!name.equals("nano_saber")||!active(tool))return;
        drain(tool,400,attacker);
        if(attacker instanceof Player a&&victim instanceof Player b&&!a.canHarmPlayer(b))return;
        for(var part:PARTS){
            if(Charge.get(tool)<2000)break;
            var armor=victim.getItemBySlot(part);
            var id=Stacks.id(armor);int n=id.startsWith("ic2:nano_")?48000:id.startsWith("ic2:quantum_")?300000:0;
            if(n<=0)continue;
            Charge.extract(armor,n,3,true,false);
            if(Charge.get(armor)<1)victim.setItemSlot(part,ItemStack.EMPTY);
            drain(tool,2000,attacker);
        }
    }
}
