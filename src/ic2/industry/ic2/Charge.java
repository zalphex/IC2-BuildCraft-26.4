package industry.ic2;

import java.util.*;
import java.util.function.Supplier;
import com.mojang.serialization.Codec;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.*;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.minecraft.world.item.component.CustomModelData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Exact integer EU independent of vanilla durability. Charge transfer never edits a stack of several batteries. */
public final class Charge {
    private static final DeferredRegister.DataComponents TYPES=DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE,"ic2");
    static final Supplier<DataComponentType<Integer>> EU=TYPES.<Integer>registerComponentType("charge",
        b->b.persistent(Codec.intRange(0,Integer.MAX_VALUE)).networkSynchronized(ByteBufCodecs.VAR_INT).ignoreSwapAnimation());
    static final Supplier<DataComponentType<Integer>> WEAR=TYPES.<Integer>registerComponentType("wear",
        b->b.persistent(Codec.intRange(0,Integer.MAX_VALUE)).networkSynchronized(ByteBufCodecs.VAR_INT).ignoreSwapAnimation());
    static final Supplier<DataComponentType<net.minecraft.world.item.component.ItemContainerContents>> PATTERNS=TYPES.<net.minecraft.world.item.component.ItemContainerContents>registerComponentType("patterns",
        b->b.persistent(net.minecraft.world.item.component.ItemContainerContents.CODEC).networkSynchronized(net.minecraft.world.item.component.ItemContainerContents.STREAM_CODEC));
    public record Spec(int capacity,int rate,int tier,int cost,boolean supply) {}
    private static final Map<String,Spec> ITEMS=new LinkedHashMap<>();
    private static final Spec DEBUG=new Spec(Integer.MAX_VALUE,Integer.MAX_VALUE,Integer.MAX_VALUE,0,true);
    private static final Spec ATTACHED=new Spec(30000,60,1,0,false);
    static {
        for(var r:Content.rows(Charge.class,"ic2-batteries.tsv"))ITEMS.put(r[0],
            new Spec(Integer.parseInt(r[1]),Integer.parseInt(r[2]),Integer.parseInt(r[3]),0,true));
        tool("drill",30000,100,1,50);
        tool("diamond_drill",30000,100,1,80);
        tool("iridium_drill",300000,1000,3,800);
        tool("electric_hoe",10000,100,1,50);
        tool("electric_treetap",10000,100,1,50);
        tool("wind_meter",10000,100,1,50);
        tool("electric_wrench",12000,250,1,100);
        tool("cropnalyzer",100000,128,2,0);
        tool("scanner",100000,128,1,50);
        tool("advanced_scanner",1000000,512,2,250);
        tool("chainsaw",30000,100,1,100);
        tool("obscurator",100000,250,2,0);
        tool("mining_laser",300000,512,3,100);
        tool("nano_saber",160000,500,3,10);
        tool("jetpack_electric",30000,60,1,0);
        tool("nightvision_goggles",200000,200,1,0);
        ITEMS.put("lappack",new Spec(20000000,2500,4,0,true));
        ITEMS.put("batpack",new Spec(60000,100,1,0,true));
        ITEMS.put("advanced_batpack",new Spec(600000,1000,2,0,true));
        ITEMS.put("energy_pack",new Spec(2000000,1000,3,0,true));
        for(String part:List.of("helmet","chestplate","leggings","boots")){
            tool("nano_"+part,1000000,1600,3,0);
            tool("quantum_"+part,10000000,12000,4,0);
        }
    }
    private static void tool(String name,int cap,int rate,int tier,int cost){ITEMS.put(name,new Spec(cap,rate,tier,cost,false));}
    static void register(IEventBus bus){
        TYPES.register(bus);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(Charge::tooltip);
    }
    /** Three significant figures with IC2's SI prefixes. Avoid locale-dependent
     * rounding and string formatting in the frequently executed tooltip hook. */
    public static String metric(int energy){
        if(energy<1000)return energy+" ";
        int unit=energy<1_000_000?1_000:energy<1_000_000_000?1_000_000:1_000_000_000;
        String suffix=unit==1_000?" k":unit==1_000_000?" M":" G";
        int scale=energy/unit<10?100:energy/unit<100?10:1;
        int n=(int)(((long)energy*scale+unit/2)/unit);
        if(n%scale==0)return n/scale+suffix;
        int decimal=n%scale;
        return n/scale+"."+(scale==100&&decimal<10?"0":"")+(decimal%10==0?decimal/10:decimal)+suffix;
    }
    public static Component status(ItemStack stack,Spec spec){
        return Component.literal(spec==DEBUG?"infinite EU":metric(get(stack))+"/"+metric(spec.capacity())+" EU");
    }
    public static Component powerTier(Spec spec){
        return Component.translatableWithFallback("ic2.item.tooltip.PowerTier","Power tier %s",spec.tier());
    }
    private static void tooltip(ItemTooltipEvent event){
        var s=event.getItemStack();
        ItemDetails.describe(s,event.getToolTip());
        var data=spec(s);
        if(data==null)return;
        var lines=event.getToolTip();
        if(Suit.attached(s))lines.add(Component.translatable("ic2.jetpackAttached").withStyle(net.minecraft.ChatFormatting.YELLOW));
        lines.add(status(s,data));
        if(event.getFlags().hasShiftDown()||event.getFlags().shouldDisplayAllInformation())
            lines.add(powerTier(data));
    }
    static Spec spec(String id){return ITEMS.get(id);}
    public static Spec spec(ItemStack stack) {
        if(stack.isEmpty())return null;
        if(stack.getItem() instanceof TestMeter)return DEBUG;
        if(stack.getItem() instanceof Equipment.Cell c)return c.spec;
        return stack.has(DataComponents.CUSTOM_DATA) && Stacks.flag(stack,"ic2_jetpack") ? ATTACHED : null;
    }
    public static boolean battery(ItemStack stack){return stack.getItem() instanceof Equipment.Cell c && c.battery;}
    public static int get(ItemStack stack){return stack.isEmpty()?0:stack.getItem() instanceof TestMeter?Integer.MAX_VALUE:stack.getOrDefault(EU.get(),0);}
    public static int capacity(ItemStack stack){Spec s=spec(stack);return s==null?0:s.capacity;}
    public static void set(ItemStack stack,long value) {
        Spec s=spec(stack);
        if(s==null||s==DEBUG||stack.getCount()!=1)return;
        int n=Math.clamp(value,0,s.capacity);
        if(n==0)stack.remove(EU.get());else stack.set(EU.get(),n);
        if(battery(stack)) {
            stack.set(DataComponents.MAX_STACK_SIZE,n==0?16:1);
            if(n==0)stack.remove(DataComponents.CUSTOM_MODEL_DATA);
            else stack.set(DataComponents.CUSTOM_MODEL_DATA,new CustomModelData(List.of((float)n/s.capacity),List.of(),List.of(),List.of()));
        }
    }
    public static int insert(ItemStack stack,int eu,int tier,boolean ignoreRate) {
        Spec s=spec(stack);
        if(s==DEBUG)return Math.max(eu,0);
        if(s==null || s.tier>tier || stack.getCount()!=1 || eu<=0)return 0;
        int now=get(stack);
        int n=Math.min(s.capacity-now,ignoreRate?eu:Math.min(eu,s.rate));
        if(n>0)set(stack,(long)now+n);
        return Math.max(n,0);
    }
    public static int extract(ItemStack stack,int eu,int tier,boolean ignoreRate,boolean external) {
        Spec s=spec(stack);
        if(s==DEBUG)return Math.max(eu,0);
        if(s==null||s.tier>tier||external&&!s.supply||stack.getCount()!=1||eu<=0)return 0;
        int now=get(stack);
        int n=Math.min(now,ignoreRate?eu:Math.min(eu,s.rate));
        if(n>0)set(stack,now-n);
        return n;
    }
    private static final net.minecraft.world.entity.EquipmentSlot[] PARTS={
        net.minecraft.world.entity.EquipmentSlot.FEET,net.minecraft.world.entity.EquipmentSlot.LEGS,
        net.minecraft.world.entity.EquipmentSlot.CHEST,net.minecraft.world.entity.EquipmentSlot.HEAD};
    public static void fromArmor(ItemStack tool,net.minecraft.world.entity.LivingEntity user){
        if(user==null||user.level().isClientSide()||tool.isEmpty())return;
        int need=capacity(tool)-get(tool);
        if(need<=0)return;
        for(var part:PARTS){
            var cell=user.getItemBySlot(part);
            if(cell.isEmpty()||cell==tool)continue;
            need-=transfer(cell,tool,need,true);
            if(need<=0)return;
        }
    }
    public static boolean use(ItemStack stack,int cost,net.minecraft.world.entity.LivingEntity user){
        fromArmor(stack,user);
        if(!use(stack,cost))return false;
        fromArmor(stack,user);return true;
    }
    public static boolean use(ItemStack stack,int eu) {
        if(eu<0||stack.getCount()!=1||get(stack)<eu)return false;
        return eu==0 || extract(stack,eu,Integer.MAX_VALUE,true,false)==eu;
    }
    public static int transfer(ItemStack from,ItemStack to,int limit,boolean fast) {
        var src=spec(from);var dst=spec(to);
        if(src==null||dst==null||!src.supply||src.tier<dst.tier||from==to||from.getCount()!=1||to.getCount()!=1)return 0;
        int moved=insert(to,Math.min(get(from),fast?limit:Math.min(src.rate,limit)),src.tier,fast);
        if(moved>0)set(from,get(from)-moved);
        return moved;
    }
    private Charge(){}
}
