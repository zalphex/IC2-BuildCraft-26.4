package industry.ic2;

import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;

public final class Drink extends Item {
    private static final String[] SOLID={"Watery ","Clear ","Lite ","","Strong ","Thick ","Stodge "};
    private static final String[] HOPS={"Soup ","Alcfree ","White ","","Dark ","Full ","Black "};
    private static final String[] AGE={"Brew","Youngster","Beer","Ale","Dragonblood","Black Stuff"};
    private static final String[] MODELS={"beer_brew","beer_youngster","beer_beer","beer_ale","beer_dragon_blood","beer_black_stuff","rum"};
    private static final int[] DURATION={300,600,900,1200,1600,2000,2400};
    private static final float[] INTENSITY={.4F,.75F,1F,1.5F,2F};
    private final String kind;
    Drink(String name,Properties p){super(p.stacksTo(1));kind=name;}
    public static ItemStack filled(int meta){
        var s=new ItemStack(Stacks.ic("booze_mug"));Stacks.update(s,t->t.putInt("brew",meta));
        Stacks.model(s,MODELS[(meta&3)==2?6:stage(meta)]);return s;
    }
    private static int stage(int code){return Math.min(5,(code>>>13)&7);}
    private static int hops(int code){return Math.min(6,(code>>>10)&7);}
    private static int solid(int code){return Math.min(6,(code>>>7)&7);}
    @Override public Component getName(ItemStack stack){
        if(!kind.equals("booze_mug"))return super.getName(stack);
        int meta=Stacks.data(stack).getIntOr("brew",0);
        if((meta&3)==2)return Component.translatableWithFallback("ic2.rum","Rum");
        if((meta&3)!=1)return super.getName(stack);
        int age=stage(meta);
        return Component.literal((age==5?"":SOLID[solid(meta)]+HOPS[hops(meta)])+AGE[age]);
    }
    @Override public int getUseDuration(ItemStack stack,LivingEntity entity){return 32;}
    @Override public ItemUseAnimation getUseAnimation(ItemStack stack){return ItemUseAnimation.DRINK;}
    @Override public InteractionResult use(Level world,Player user,InteractionHand hand){
        user.startUsingItem(hand);return InteractionResult.CONSUME;
    }
    @Override public ItemStack finishUsingItem(ItemStack stack,Level world,LivingEntity living){
        if(!world.isClientSide()){
            if(!kind.equals("booze_mug"))coffee(living);
            else {
                int value=Stacks.data(stack).getIntOr("brew",0);
                if((value&3)==2){
                    if(((value>>7)&127)<100)spoiled(living);
                    else{
                        int previous=amplifier(living,MobEffects.RESISTANCE);
                        increase(living,MobEffects.FIRE_RESISTANCE,0,2,600);
                        increase(living,MobEffects.RESISTANCE,2,2,600);
                        if(previous>=0)increase(living,MobEffects.BLINDNESS,0,2,600);
                        if(previous>=1)increase(living,MobEffects.NAUSEA,0,2,600);
                    }
                }else if((value&3)==1)beer(living,value);
            }
        }
        return new ItemStack(Stacks.ic("empty_mug"));
    }
    private void coffee(LivingEntity user){
        boolean cold=kind.equals("cold_coffee_mug"),milk=kind.equals("coffee_mug");
        int max=cold?1:milk?6:5,extra=cold?600:1200;
        int highest=Math.max(caffeine(user,MobEffects.SPEED,max,extra),caffeine(user,MobEffects.HASTE,max,extra))-(milk?2:0);
        if(highest>=3)user.addEffect(new MobEffectInstance(MobEffects.NAUSEA,(highest-2)*200));
        if(highest>=4)user.addEffect(new MobEffectInstance(MobEffects.INSTANT_DAMAGE,1,highest-3));
    }
    private static int caffeine(LivingEntity user,Holder<MobEffect> effect,int cap,int extra){
        var old=user.getEffect(effect);
        int amp=old==null?0:old.getAmplifier()+(old.getAmplifier()<cap?1:0);
        user.addEffect(new MobEffectInstance(effect,old==null?300:old.getDuration()+extra,amp));
        return old==null?1:amp;
    }
    private static int amplifier(LivingEntity user,Holder<MobEffect> type){var effect=user.getEffect(type);return effect==null?-1:effect.getAmplifier();}
    private static void increase(LivingEntity user,Holder<MobEffect> effect,int max,float intensity,int duration){
        var old=user.getEffect(effect);
        int amp=0;
        if(old!=null){
            int remaining=old.getDuration();
            duration=remaining+Math.clamp((int)(duration*(1+intensity*2)-remaining)/2,0,duration);
            amp=old.getAmplifier();if(amp<max)amp++;
        }
        user.addEffect(new MobEffectInstance(effect,duration,amp));
    }
    private static void beer(LivingEntity user,int v){
        int age=stage(v);
        if(age==5){spoiled(user);return;}
        int hops=hops(v),duration=DURATION[solid(v)];float strength=INTENSITY[age];
        if(user instanceof Player player)player.getFoodData().eat(6-hops,solid(v)*.15F);
        int max=(int)(strength*hops*.5F),old=amplifier(user,MobEffects.MINING_FATIGUE);
        increase(user,MobEffects.MINING_FATIGUE,max,strength,duration);
        if(old>=0)increase(user,MobEffects.STRENGTH,max,strength,duration);
        if(old>0)increase(user,MobEffects.SLOWNESS,max/2,strength,duration);
        if(old>1)increase(user,MobEffects.RESISTANCE,max-1,strength,duration);
        if(old>2)increase(user,MobEffects.NAUSEA,0,strength,duration);
        if(old>3)user.addEffect(new MobEffectInstance(MobEffects.INSTANT_DAMAGE,1,user.getRandom().nextInt(3)));
    }
    private static void spoiled(LivingEntity user){
        switch(user.getRandom().nextInt(6)){
            case 1->user.addEffect(new MobEffectInstance(MobEffects.NAUSEA,1200));
            case 2->user.addEffect(new MobEffectInstance(MobEffects.BLINDNESS,2400));
            case 3->user.addEffect(new MobEffectInstance(MobEffects.POISON,2400));
            case 4->user.addEffect(new MobEffectInstance(MobEffects.POISON,200,2));
            case 5->user.addEffect(new MobEffectInstance(MobEffects.INSTANT_DAMAGE,1,user.getRandom().nextInt(4)));
        }
    }
}
