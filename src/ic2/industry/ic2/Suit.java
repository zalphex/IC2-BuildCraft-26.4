package industry.ic2;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import static net.minecraft.world.entity.EquipmentSlot.*;
import static industry.ic2.Stacks.*;
import static industry.ic2.Controls.*;

/** IC2 electric and protective suits, including server-side energy costs and local movement prediction. */
public final class Suit {
    private static final EquipmentSlot[] PARTS={HEAD,CHEST,LEGS,FEET};
    private static final double[] SHARE={.15,.4,.3,.15};
    private static final String[] HUD={"disabled","basic","extended","advanced"};
    private static final Map<Player,Motion> CLIENT=new WeakHashMap<>(),SERVER=new WeakHashMap<>();
    private static class Motion {
        boolean grounded=true;
        float jump;
        int sprint;
        double fraction;
        int lastX,lastZ;
        boolean walking;
        int masks;
        long visor,hover;
        boolean jet;
    }
    static void register(){
        NeoForge.EVENT_BUS.addListener(Suit::before);
        NeoForge.EVENT_BUS.addListener(Suit::protect);
        NeoForge.EVENT_BUS.addListener(Suit::fall);
        NeoForge.EVENT_BUS.addListener(Suit::trackPack);
        NeoForge.EVENT_BUS.addListener(Suit::afterArmor);
    }
    private Suit(){}
    private record Worn(ItemStack source,int charge,long tick){}
    private static final Map<Player,Worn> worn=new WeakHashMap<>();
    public static boolean attached(ItemStack stack){
        return !stack.isEmpty()&&stack.has(net.minecraft.core.component.DataComponents.CUSTOM_DATA)&&flag(stack,"ic2_jetpack");
    }
    private static void trackPack(ArmorHurtEvent event){
        if(!(event.getEntity() instanceof Player p)||p.level().isClientSide())return;
        var stack=event.getArmorItemStack(CHEST);
        if(attached(stack)&&p.getItemBySlot(CHEST)==stack&&stack.isDamageableItem())
            worn.put(p,new Worn(stack,Charge.get(stack),p.level().getGameTime()));
    }
    private static void afterArmor(LivingDamageEvent.Pre event){
        if(!(event.getEntity() instanceof Player p)||p.level().isClientSide())return;
        var old=worn.remove(p);
        if(old!=null&&old.tick==p.level().getGameTime())release(p,old.source,old.charge);
    }
    private static void release(Player p,ItemStack old,int energy){
        if(!old.isEmpty()||!p.getItemBySlot(CHEST).isEmpty())return;
        var pack=of("ic2:jetpack_electric");
        Charge.set(pack,energy);
        p.setItemSlot(CHEST,pack);
    }
    private static void protect(LivingIncomingDamageEvent event){
        var entity=event.getEntity();
        if(!(entity.level() instanceof ServerLevel)||event.getAmount()<=0)return;
        var source=event.getSource();
        if(source.is(DamageTypeTags.BYPASSES_INVULNERABILITY))return;
        boolean fall=source.is(DamageTypes.FALL);
        var helmet=entity.getItemBySlot(HEAD);
        if(helmet.is(ic("hazmat_helmet"))&&Protection.sealed(entity)){
            boolean lava=source.is(DamageTypes.IN_FIRE)||source.is(DamageTypes.LAVA)||source.is(DamageTypes.HOT_FLOOR);
            var key=source.typeHolder().getRegisteredName();
            if(lava||source.is(DamageTypes.ON_FIRE)||source.is(DamageTypes.IN_WALL)||key.equals("ic2:electricity")||key.equals("ic2:radiation")){
                if(lava)entity.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,60,1));
                event.setCanceled(true);return;
            }
        }
        double remaining=event.getAmount();
        var boots=entity.getItemBySlot(FEET);
        if(fall){
            if(boots.is(ic("quantum_boots")))remaining-=absorb(entity,FEET,boots,remaining,20000,false);
            if(boots.is(ic("nano_boots"))||boots.is(ic("rubber_boots")))
                remaining-=absorb(entity,FEET,boots,remaining*(remaining<8?1:.875),boots.is(ic("nano_boots"))?5000:0,true);
            var legs=entity.getItemBySlot(LEGS);
            if(legs.is(ic("quantum_leggings")))remaining-=absorb(entity,LEGS,legs,remaining*.8,20000,false);
        }
        // All pieces of one priority share the same incoming amount, normalised when their total exceeds one.
        for(int pass=0;pass<2&&remaining>0;pass++){
            if(pass==1&&source.is(DamageTypeTags.BYPASSES_ARMOR)&&!fall)break;
            double sum=0;
            double[] fractions=null;
            for(int i=0;i<4;i++){
                var armor=entity.getItemBySlot(PARTS[i]);if(armor.isEmpty())continue;
                if(fall&&(i==3||i==2&&armor.is(ic("quantum_leggings"))))continue;
                String name=id(armor);
                double portion=pass==0?name.startsWith("ic2:quantum_")?SHARE[i]*(i==1?1.2:1):0:
                    name.startsWith("ic2:nano_")&&!source.is(DamageTypeTags.BYPASSES_ARMOR)?SHARE[i]*.9:
                    name.startsWith("ic2:hazmat_")||name.equals("ic2:rubber_boots")?.05:0;
                if(portion<=0)continue;
                if(fractions==null)fractions=new double[4];
                double limit=armor.getItem() instanceof Equipment.Cell?Charge.get(armor)/(pass==0?20000d:5000d):
                    (armor.getMaxDamage()-armor.getDamageValue()+2)/2;
                portion=Math.min(portion,limit/remaining);
                fractions[i]=portion;sum+=portion;
            }
            if(fractions==null||sum<=0)continue;
            double part=remaining/Math.max(1,sum);
            for(int i=0;i<4;i++)if(fractions[i]>0){
                var armor=entity.getItemBySlot(PARTS[i]);
                remaining-=absorb(entity,PARTS[i],armor,part*fractions[i],pass==0?20000:armor.getItem() instanceof Equipment.Cell?5000:0,false);
            }
        }
        if(remaining<1e-6)event.setCanceled(true);else if(remaining<event.getAmount())event.setAmount((float)remaining);
    }
    private static double absorb(LivingEntity p,EquipmentSlot part,ItemStack s,double wanted,int cost,boolean fall){
        double max=cost>0?Charge.get(s)/(double)cost:(s.getMaxDamage()-s.getDamageValue()+2)*(fall?2:.5);
        double applied=Math.min(max,wanted);
        if(applied<=0)return 0;
        int damage=Math.max(1,(int)applied);
        if(cost>0)Charge.extract(s,Math.min(Charge.get(s),cost*damage),Integer.MAX_VALUE,true,false);
        else{
            int energy=part==CHEST&&attached(s)?Charge.get(s):-1;
            s.hurtAndBreak(fall?(damage+1)/2:damage*2,p,part);
            if(energy>=0&&p instanceof Player wearer)release(wearer,s,energy);
        }
        return applied;
    }
    private static void fall(LivingFallEvent event){
        var p=event.getEntity();
        if(!(p.level() instanceof ServerLevel)||event.getDistance()<=0)return;
        var boots=p.getItemBySlot(FEET);
        boolean quantum=boots.is(ic("quantum_boots"));
        int damage=Math.max(0,(int)event.getDistance()-(quantum?10:3));
        if(!quantum&&damage>=8)return;
        if(quantum||boots.is(ic("nano_boots"))){
            int cost=Math.clamp((long)damage*(quantum?20000:5000),0,Integer.MAX_VALUE);
            if(Charge.use(boots,cost))event.setCanceled(true);
        }else if(boots.is(ic("rubber_boots"))){
            int impact=(damage+1)/2;
            if(impact<=boots.getMaxDamage()-boots.getDamageValue()){
                if(impact>0)boots.hurtAndBreak(impact,p,FEET);
                event.setCanceled(true);
            }
        }
    }
    public static boolean jetpack(ItemStack chest){
        return !chest.isEmpty()&&(chest.is(ic("jetpack"))||chest.is(ic("jetpack_electric"))||chest.is(ic("quantum_chestplate"))||attached(chest));
    }
    public static boolean flying(Player p){
        var m=(p.level().isClientSide()?CLIENT:SERVER).get(p);return m!=null&&m.jet;
    }
    public static int hud(ItemStack s){
        return s.is(ic("nano_helmet"))||s.is(ic("quantum_helmet"))?data(s).getIntOr("hud",0)&3:0;
    }
    private static void before(PlayerTickEvent.Pre e){
        var p=e.getEntity();
        if(p.level().isClientSide()&&!p.isLocalInstanceAuthoritative())return;
        if(!p.level().isClientSide())worn.remove(p);
        int flags=0;
        for(int b=1;b<=FORWARD;b<<=1)if(held(p,b))flags|=b;
        update(p,flags);
    }
    public static void update(Player p,int keys){
        if(p.isSpectator()||!p.isAlive())return;
        var helmet=p.getItemBySlot(HEAD);var chest=p.getItemBySlot(CHEST);var legs=p.getItemBySlot(LEGS);var boots=p.getItemBySlot(FEET);
        boolean client=p.level().isClientSide();
        var map=client?CLIENT:SERVER;
        if(helmet.isEmpty()&&chest.isEmpty()&&legs.isEmpty()&&boots.isEmpty()){map.remove(p);return;}
        var m=map.computeIfAbsent(p,k->new Motion());
        long tick=p.level().getGameTime();
        if(!client){
            if(helmet.is(ic("quantum_helmet")))quantum(p,helmet);
            if(helmet.is(ic("hazmat_helmet")))hazmat(p);
            if(helmet.is(ic("solar_helmet"))&&Charge.spec(chest)!=null){
                m.fraction+=Environment.sunlight((ServerLevel)p.level(),p.blockPosition());
                if(m.fraction>=1){
                    int eu=(int)m.fraction;m.fraction-=eu;
                    Charge.insert(chest,eu,Integer.MAX_VALUE,true);
                }
            }
            if(boots.is(ic("static_boots"))&&Charge.spec(chest)!=null&&!p.isPassenger()&&!p.isInWater()){
                int x=(int)p.getX(),z=(int)p.getZ();
                double distance=m.walking?Math.hypot(m.lastX-x,m.lastZ-z):0;
                if(!m.walking||distance>=5){
                    m.lastX=x;m.lastZ=z;m.walking=true;
                    if(distance>=5)Charge.insert(chest,Math.min(3,(int)(distance/5)),Integer.MAX_VALUE,true);
                }
            }else m.walking=false;
            if(chest.is(ic("quantum_chestplate")))p.clearFire();
        }
        if(!client&&(helmet.is(ic("quantum_helmet"))||helmet.is(ic("nano_helmet"))||helmet.is(ic("nightvision_goggles"))))
            vision(p,helmet,keys,m,tick);
        m.jet=jetpack(chest)&&fly(p,chest,keys,m,tick,client);
        if(legs.is(ic("quantum_leggings"))&&Charge.get(legs)>=1000&&(p.onGround()||p.isInWater())&&(keys&FORWARD)!=0&&(Balance.SPRINT.get()?p.isSprinting():(keys&BOOST)!=0)){
            if(!client&&++m.sprint>=10){m.sprint=0;Charge.use(legs,1000);}
            if(p.isInWater()&&(keys&JUMP)!=0)p.setDeltaMovement(p.getDeltaMovement().add(0,.1,0));
            p.moveRelative(p.isInWater()?.1f:.22f,new Vec3(0,0,1));
        }
        if(boots.is(ic("quantum_boots"))){
            if(p.onGround())m.jump=Charge.get(boots)>=4000?1:0;
            boolean jump=(keys&(JUMP|BOOST))==(JUMP|BOOST);
            if(!client&&m.grounded&&!p.onGround()&&jump)Charge.use(boots,4000);
            if(client&&m.jump>0&&p.getDeltaMovement().y>=0&&!p.isInWater()){
                if(jump){
                    double boost=m.jump==1?3.5:1;
                    p.setDeltaMovement(p.getDeltaMovement().multiply(boost,1,boost).add(0,m.jump*.3,0));m.jump*=.75f;
                }else if(m.jump<1)m.jump=0;
            }
        }else m.jump=0;
        m.grounded=p.onGround();m.masks=keys;
    }

    private static void vision(Player p,ItemStack helmet,int keys,Motion m,long tick){
        if(tick>=m.visor&&(keys&ALT)!=0){
            if((keys&MODE)!=0){
                boolean on=!flag(helmet,"vision");
                Stacks.update(helmet,t->t.putBoolean("vision",on));
                p.sendOverlayMessage(Component.translatable("ic2.suit.night",Component.translatable(on?"options.on":"options.off")));
                m.visor=tick+10;
            }else if((keys&INFO)!=0&&!helmet.is(ic("nightvision_goggles"))){
                int mode=(hud(helmet)+1)&3;
                Stacks.update(helmet,t->t.putInt("hud",mode));
                p.sendOverlayMessage(Component.translatable("ic2.hud."+HUD[mode]));
                m.visor=tick+10;
            }
        }
        if(flag(helmet,"vision")&&Charge.use(helmet,1,p)){
            boolean bright=p.level().getMaxLocalRawBrightness(p.blockPosition())>8;
            p.removeEffect(bright?MobEffects.NIGHT_VISION:MobEffects.BLINDNESS);
            p.addEffect(new MobEffectInstance(bright?MobEffects.BLINDNESS:MobEffects.NIGHT_VISION,bright?100:300,0,true,true));
        }
    }
    private static boolean fly(Player p,ItemStack pack,int keys,Motion m,long tick,boolean client){
        boolean fuel=pack.is(ic("jetpack")),quantum=pack.is(ic("quantum_chestplate"));
        boolean jump=(keys&JUMP)!=0;
        boolean hover=flag(pack,"hover");
        if(tick>=m.hover&&jump&&(keys&MODE)!=0){
            hover=!hover;m.hover=tick+10;
            if(!client)hover(p,pack,hover);
        }
        if(!jump&&!hover)return false;
        int available=fuel?volume(pack):Charge.get(pack),capacity=fuel?30000:Charge.capacity(pack);
        if(available==0||capacity<=0)return false;
        float power=fuel||quantum?1:.7f;
        float level=available/(float)capacity,drop=fuel?.2f:.05f;
        if(level<=drop)power*=level/drop;
        if((keys&FORWARD)!=0)p.moveRelative(.02f,new Vec3(0,0,.4f*power*(hover?1:.15f)*2));
        int maxHeight=(int)((p.level().getMaxY()+1)/(fuel?1:quantum?.9:1.28));
        if(p.getY()>maxHeight-25)power*=(float)Math.max(0,(maxHeight-p.getY())/25);
        var motion=p.getDeltaMovement();
        double dy=Math.min(motion.y+power*.2f,.6f);
        if(hover){
            double cap=((jump?1:0)-(p.isShiftKeyDown()?1:0))*(fuel?.2:.1);
            if(dy>cap)dy=Math.max(motion.y,cap);
        }
        p.setDeltaMovement(motion.x,dy,motion.z);
        p.resetFallDistance();
        if(!client){
            if(p instanceof ServerPlayer server&&server.connection!=null)server.connection.resetFlyingTicks();
            if(!p.onGround()){
                int used=hover?1:2;
                if(fuel){if(available>=used)fillCell(pack,"ic2:biogas",available-used);}
                else Charge.extract(pack,used+6,Integer.MAX_VALUE,true,false);
            }else if(hover)hover(p,pack,false);
        }
        return true;
    }
    private static void hover(Player player,ItemStack pack,boolean value){
        Stacks.update(pack,t->t.putBoolean("hover",value));
        player.sendOverlayMessage(Component.translatable("ic2.suit.hover",Component.translatable(value?"options.on":"options.off")));
    }
    static boolean canStore(Player p,ItemStack item){
        int n=item.getCount();
        for(int i=0;i<36;i++){
            var stack=p.getInventory().getItem(i);
            if(stack.isEmpty())return true;
            if(ItemStack.isSameItemSameComponents(item,stack))n-=stack.getMaxStackSize()-stack.getCount();
            if(n<=0)return true;
        }
        return false;
    }
    private static void quantum(Player p,ItemStack helmet){
        if(p.getAirSupply()<100&&Charge.use(helmet,1000))p.setAirSupply(p.getAirSupply()+200);
        if(Charge.get(helmet)>=1000&&p.getFoodData().needsFood()){
            for(int i=0;i<36;i++){
                var food=p.getInventory().getItem(i);
                if(!food.is(ic("filled_tin_can")))continue;
                if(Equipment.eatCan(p,food))Charge.use(helmet,1000);
                break;
            }
        }
        for(var effect:List.copyOf(p.getActiveEffects())){
            var type=effect.getEffect();
            int cost=type.is(MobEffects.POISON)||type.is(Radiation.EFFECT)?10000:type.is(MobEffects.WITHER)?25000:0;
            if(cost>0&&Charge.use(helmet,cost*(effect.getAmplifier()+1)))p.removeEffect(type);
        }
    }
    private static void hazmat(Player p){
        if(p.isOnFire()&&Protection.sealed(p)){
            if(p.isInLava())p.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,20,0,true,true));
            p.clearFire();
        }
        int air=p.getAirSupply();
        if(air>100)return;
        int need=(300-air)*1000/150,total=0;
        for(int i=0;i<36&&need>=7;i++){
            var s=p.getInventory().getItem(i);
            if(!s.is(ic("fluid_cell"))||!"ic2:air".equals(fluid(s)))continue;
            int supplied=Math.min(need,volume(s));
            if(supplied<7)continue;
            var fresh=s.copyWithCount(1);
            fillCell(fresh,"ic2:air",volume(s)-supplied);
            if(s.getCount()>1){
                if(!canStore(p,fresh))continue;
                s.shrink(1);p.getInventory().add(fresh);
            }else p.getInventory().setItem(i,fresh);
            total+=supplied;need-=supplied;
        }
        if(total>0)p.setAirSupply(air+total*150/1000);
    }
}