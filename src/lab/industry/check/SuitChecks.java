package industry.check;

import industry.ic2.*;
import static industry.ic2.Stacks.*;
import static industry.ic2.IndustrialMachine.*;
import static industry.check.IndustrialChecks.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.*;
import static net.minecraft.world.entity.EquipmentSlot.*;

final class SuitChecks {
    private static Player user(GameTestHelper h){
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        p.setPos(net.minecraft.world.phys.Vec3.atCenterOf(h.absolutePos(new BlockPos(4,2,4))));
        return p;
    }
    private static ItemStack wear(Player player,EquipmentSlot part,String name,int charge){
        var item=stack(name);
        Charge.set(item,charge);player.setItemSlot(part,item);return item;
    }
    static void mounted(GameTestHelper h){
        var level=h.getLevel();var p=LabPlayers.survival(h);
        p.snapTo(net.minecraft.world.phys.Vec3.atCenterOf(h.absolutePos(new BlockPos(4,2,4))));
        var source=stack("jetpack_electric");Charge.set(source,23999);
        var armor=new ItemStack(Items.DIAMOND_CHESTPLATE);
        armor.setDamageValue(armor.getMaxDamage()-1);
        var recipe=Craft.craft(level,3,1,List.of(source,stack("jetpack_attachment_plate"),armor),null);
        h.assertTrue(recipe!=null&&Suit.attached(recipe.result()),"mount");
        var combined=recipe.result();
        h.assertTrue(combined.getDamageValue()==armor.getDamageValue()&&Charge.get(combined)==23999,"armor wear and charge independent");
        var hints=combined.getTooltipLines(Item.TooltipContext.of(level),p,TooltipFlag.NORMAL);
        h.assertTrue(hints.stream().anyMatch(c->c.getString().contains("24 k/30 k EU")),"attached charge "+hints);
        h.assertTrue(Charge.metric(0).equals("0 ")&&Charge.metric(1020).equals("1.02 k")&&Charge.metric(10600000).equals("10.6 M"),"engineering display");
        p.setItemSlot(CHEST,combined);
        Suit.update(p,Controls.JUMP);
        int charge=Charge.get(combined);
        h.assertTrue(charge==23991&&p.getDeltaMovement().y>0,"attached flight "+charge);
        var hit=p.hurtServer(level,p.damageSources().cactus(),6f);
        var result=p.getItemBySlot(CHEST);
        h.assertTrue(result.is(ic("jetpack_electric"))&&Charge.get(result)==charge,"recover only pack on armor break "+result+" "+Charge.get(result)+" dmg="+result.getDamageValue()+"/"+result.getMaxDamage()+" hit="+hit+" hp="+p.getHealth()+" gm="+p.gameMode.getGameModeForPlayer());
        p.setItemSlot(CHEST,ItemStack.EMPTY);
        h.runAfterDelay(3,()->{
            h.assertTrue(p.getItemBySlot(CHEST).isEmpty(),"no duplicate");
            h.succeed();
        });
    }
    static void jets(GameTestHelper h){
        var p=user(h);p.setOnGround(false);
        var pack=wear(p,CHEST,"jetpack_electric",30000);
        p.setDeltaMovement(0,0,0);Suit.update(p,Controls.JUMP);
        h.assertTrue(Charge.get(pack)==29992&&Math.abs(p.getDeltaMovement().y-.14)<1E-5,"full thrust "+p.getDeltaMovement().y);
        p.setDeltaMovement(0,0,0);Suit.update(p,Controls.JUMP|Controls.MODE);
        h.assertTrue(flag(pack,"hover")&&Charge.get(pack)==29985&&Math.abs(p.getDeltaMovement().y-.1)<1E-5,"hover");
        p.setDeltaMovement(0,-.05,0);Suit.update(p,0);
        h.assertTrue(Charge.get(pack)==29978&&Math.abs(p.getDeltaMovement().y)<1E-5,"hold height");
        p.setOnGround(true);Suit.update(p,0);
        h.assertTrue(!flag(pack,"hover")&&Charge.get(pack)==29978,"grounded");
        var fuel=wear(p,CHEST,"jetpack",0);fillCell(fuel,"ic2:biogas",28000);
        p.setOnGround(false);p.setDeltaMovement(0,0,0);Suit.update(p,Controls.JUMP);
        h.assertTrue(volume(fuel)==27998&&Math.abs(p.getDeltaMovement().y-.2)<1E-5,"gas pack");h.succeed();
    }
    static void damages(GameTestHelper h){
        var p=user(h);
        for(var part:List.of(HEAD,CHEST,LEGS,FEET))
            wear(p,part,"nano_"+switch(part){case HEAD->"helmet";case CHEST->"chestplate";case LEGS->"leggings";default->"boots";},100000);
        var bypass=NeoForge.EVENT_BUS.post(new LivingIncomingDamageEvent(p,new DamageContainer(p.damageSources().generic(),10)));
        h.assertTrue(!bypass.isCanceled()&&bypass.getAmount()==10,"armor bypass damage");
        var hit=NeoForge.EVENT_BUS.post(new LivingIncomingDamageEvent(p,new DamageContainer(p.damageSources().playerAttack(user(h)),10)));
        h.assertTrue(!hit.isCanceled()&&Math.abs(hit.getAmount()-1)<.01&&Charge.get(p.getItemBySlot(CHEST))==85000,"nano damage "+hit.getAmount());
        var foot=p.getItemBySlot(FEET);int before=Charge.get(foot);
        var fall=NeoForge.EVENT_BUS.post(new LivingFallEvent(p,9,1f));
        h.assertTrue(fall.isCanceled()&&Charge.get(foot)==before-30000,"nano landing");
        for(var part:List.of(HEAD,CHEST,LEGS,FEET))
            wear(p,part,"quantum_"+switch(part){case HEAD->"helmet";case CHEST->"chestplate";case LEGS->"leggings";default->"boots";},500000);
        var full=NeoForge.EVENT_BUS.post(new LivingIncomingDamageEvent(p,new DamageContainer(p.damageSources().generic(),10)));
        h.assertTrue(full.isCanceled()&&Protection.sealed(p),"full quantum armor");
        foot=p.getItemBySlot(FEET);before=Charge.get(foot);
        h.assertTrue(NeoForge.EVENT_BUS.post(new LivingFallEvent(p,19,1f)).isCanceled()&&Charge.get(foot)==before-180000,"quantum landing");
        Charge.set(p.getItemBySlot(HEAD),0);h.assertTrue(!Protection.sealed(p),"empty helmet");h.succeed();
    }
    static void head(GameTestHelper h){
        var p=user(h);
        var head=wear(p,HEAD,"quantum_helmet",500000);p.setAirSupply(55);
        p.getFoodData().setFoodLevel(17);p.getInventory().setItem(1,stack("filled_tin_can",5));
        p.addEffect(new MobEffectInstance(MobEffects.POISON,400,1));
        p.addEffect(new MobEffectInstance(Radiation.EFFECT,400,0));
        Suit.update(p,Controls.ALT|Controls.INFO);
        h.assertTrue(p.getAirSupply()==255&&p.getFoodData().getFoodLevel()==20&&p.getInventory().getItem(1).getCount()==2,"automatic food and air");
        h.assertTrue(!p.hasEffect(MobEffects.POISON)&&!p.hasEffect(Radiation.EFFECT)&&Charge.get(head)==468000,"antidote costs "+Charge.get(head));
        h.assertTrue(Suit.hud(head)==1,"basic HUD");
        var p2=user(h);var g=wear(p2,HEAD,"nightvision_goggles",800);
        Suit.update(p2,Controls.ALT|Controls.MODE);
        h.assertTrue(Charge.get(g)==799&&flag(g,"vision")&&(p2.hasEffect(MobEffects.NIGHT_VISION)||p2.hasEffect(MobEffects.BLINDNESS)),"goggles");
        h.succeed();
    }
    static void gas(GameTestHelper h){
        var p=user(h);wear(p,HEAD,"hazmat_helmet",0);wear(p,CHEST,"hazmat_chestplate",0);
        wear(p,LEGS,"hazmat_leggings",0);wear(p,FEET,"rubber_boots",0);
        var air=filled("ic2:air",1000);p.getInventory().setItem(2,air);p.setAirSupply(50);
        Suit.update(p,0);
        h.assertTrue(p.getAirSupply()==200&&volume(p.getInventory().getItem(2))==0,"air supply "+p.getAirSupply());
        h.assertTrue(NeoForge.EVENT_BUS.post(new LivingIncomingDamageEvent(p,new DamageContainer(p.damageSources().lava(),6))).isCanceled(),"sealed lava protection");
        p.addEffect(new MobEffectInstance(Radiation.EFFECT,200,1));
        var pill=stack("iodine_tablet",4);p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,pill);
        pill.getItem().use(h.getLevel(),p,net.minecraft.world.InteractionHand.MAIN_HAND);
        h.assertTrue(pill.isEmpty()&&p.getEffect(Radiation.EFFECT).getDuration()==120,"iodine");h.succeed();
    }
    static void deep(GameTestHelper h){
        var p=user(h);var chest=wear(p,CHEST,"batpack",40000);var tool=stack("drill");
        h.assertTrue(Charge.use(tool,50,p)&&Charge.get(chest)==9950&&Charge.get(tool)==30000,"armor battery");
        h.assertTrue(!Charge.use(stack("iridium_drill"),800,p),"insufficient charge tier");
        wear(p,FEET,"static_boots",0);Suit.update(p,0);
        p.setPos(p.getX()+10,p.getY(),p.getZ());Suit.update(p,0);
        h.assertTrue(Charge.get(chest)==9952,"static walking "+Charge.get(chest));
        h.succeed();
    }
}
