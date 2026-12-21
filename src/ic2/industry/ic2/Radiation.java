package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;

public final class Radiation extends MobEffect {
    private static final DeferredRegister<MobEffect> EFFECTS=DeferredRegister.create(Registries.MOB_EFFECT,"ic2");
    public static final DeferredHolder<MobEffect,Radiation> EFFECT=EFFECTS.register("radiation",Radiation::new);
    private record Dose(int duration,int level){}
    private static final Map<String,Dose> ITEMS=new HashMap<>();
    static {
        for(var row:Content.rows(Radiation.class,"ic2-radioactive.tsv"))ITEMS.put(row[0],new Dose(Integer.parseInt(row[1])*20,Integer.parseInt(row[2])));
        for(var fuel:List.of("uranium","mox"))for(var count:List.of("","dual_","quad_"))ITEMS.put(count+fuel+"_fuel_rod",new Dose(200,100));
    }
    private Radiation(){super(MobEffectCategory.HARMFUL,5149489);}
    static void register(IEventBus bus){
        EFFECTS.register(bus);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.MobEffectEvent.Remove e)->{
            if(e.getEffect().equals(EFFECT)&&e.getEntity().getUseItem().is(Items.MILK_BUCKET))e.setCanceled(true);
        });
    }
    @Override public boolean shouldApplyEffectTickThisTick(int duration,int amplifier){
        int rate=25>>amplifier;
        return rate<=0||duration%rate==0;
    }
    @Override public boolean applyEffectTick(ServerLevel world,LivingEntity entity,int amplifier){
        entity.hurtServer(world,Protection.damage(world,"radiation"),amplifier/100+.5f);
        return true;
    }
    public static boolean unsafe(ItemStack stack){return ITEMS.containsKey(Stacks.path(stack))&&Stacks.id(stack).startsWith("ic2:");}
    static void check(ItemStack stack,Entity entity,String name){
        var dose=ITEMS.get(name);
        if(dose==null||!(entity instanceof LivingEntity living)||Protection.sealed(living))return;
        var old=living.getEffect(EFFECT);
        if(old==null||old.getAmplifier()<=dose.level&&old.getDuration()<dose.duration||old.getAmplifier()<dose.level)
            living.addEffect(new MobEffectInstance(EFFECT,dose.duration,dose.level));
    }
    static void cloud(ServerLevel world,Vec3 center,int radius){
        if(radius<=0)return;
        for(var entity:world.getEntitiesOfClass(LivingEntity.class,new AABB(center,center).inflate(radius))){
            if(Protection.sealed(entity))continue;
            double distance=entity.position().distanceTo(center);
            int hunger=(int)(120*(radius-distance)),irradiation=(int)(80*(radius/3-distance));
            if(hunger>0)entity.addEffect(new MobEffectInstance(MobEffects.HUNGER,hunger));
            if(irradiation>0)entity.addEffect(new MobEffectInstance(EFFECT,irradiation));
        }
    }
    static final class Cure extends Item {
        Cure(Properties p){super(p.food(new FoodProperties.Builder().nutrition(0).saturationModifier(1).alwaysEdible().build()));}
        @Override public ItemStack finishUsingItem(ItemStack stack,Level world,LivingEntity living){
            if(!world.isClientSide()){
                for(var effect:List.of(MobEffects.NAUSEA,MobEffects.MINING_FATIGUE,MobEffects.HUNGER,MobEffects.SLOWNESS,
                    MobEffects.WEAKNESS,MobEffects.BLINDNESS,MobEffects.POISON,MobEffects.WITHER))living.removeEffect(effect);
                var radiation=living.getEffect(EFFECT);
                if(radiation!=null){
                    living.removeEffect(EFFECT);
                    if(radiation.getDuration()>600)living.addEffect(new MobEffectInstance(EFFECT,radiation.getDuration()-600,radiation.getAmplifier()));
                }
            }
            return super.finishUsingItem(stack,world,living);
        }
    }
}
