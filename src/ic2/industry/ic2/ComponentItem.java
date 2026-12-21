package industry.ic2;

import java.util.*;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.TooltipDisplay;

/** Reactor heat/durability values use a separate synchronized component, as in ICustomDamageItem. */
public final class ComponentItem extends Item {
    record Part(String kind,int limit,int first,int second,float modifier){}
    private static final Map<String,Part> TABLE=new HashMap<>();
    static {
        for(var r:Content.rows(ComponentItem.class,"ic2-reactor.tsv")){
            String kind=r[1];
            int a=Integer.parseInt(r[2]);
            int b=r.length>3&&!r[3].contains(".")?Integer.parseInt(r[3]):0;
            int c=r.length>4?Integer.parseInt(r[4]):0;
            TABLE.put(r[0],switch(kind){
                case "Uranium","MOX"->new Part(kind,kind.equals("MOX")?10000:20000,a,0,1);
                case "Plating"->new Part(kind,0,a,0,Float.parseFloat(r[3]));
                case "VentSpread"->new Part(kind,0,a,0,1);
                default->new Part(kind,a,b,c,1);
            });
        }
        TABLE.put("iridium_reflector",new Part("Reflector",0,0,0,1));
        TABLE.put("lithium_fuel_rod",new Part("Lithium",10000,0,0,1));
        TABLE.put("re_enriched_uranium",new Part("Depleted",0,0,0,1));
        TABLE.put("heatpack",new Part("HeatPack",0,1000,1,1));
        TABLE.put("depleted_isotope_fuel_rod",new Part("Isotope",10000,0,0,1));
        TABLE.put("tritium_fuel_rod",new Part("Tritium",0,0,0,1));
        for(var element:List.of("uranium","mox"))for(var cells:List.of("","dual_","quad_"))
            TABLE.put("depleted_"+cells+element+"_fuel_rod",new Part("Depleted",0,0,0,1));
    }
    final Part part;
    ComponentItem(String name,Properties p) {
        super(p.setNoCombineRepair());
        part=TABLE.get(name);
    }
    @Override public void inventoryTick(ItemStack s,net.minecraft.server.level.ServerLevel level,net.minecraft.world.entity.Entity wearer,net.minecraft.world.entity.EquipmentSlot slot){
        if(part.kind.equals("Uranium")||part.kind.equals("MOX")||part.kind.equals("Depleted"))Radiation.check(s,wearer,Stacks.path(s));
    }
    public static boolean known(String name){return TABLE.containsKey(name);}
    public static int wear(ItemStack s){return s.getOrDefault(Charge.WEAR.get(),0);}
    public static void wear(ItemStack s,int n) {
        if(n<=0)s.remove(Charge.WEAR.get());
        else s.set(Charge.WEAR.get(),n);
    }
    public static int limit(ItemStack s){return s.getItem() instanceof ComponentItem c?c.part.limit:0;}
    static int metadata(ItemStack s,ComponentItem item){
        // ItemReactorUranium (also the MOX base) used two metadata states.
        // Other gradual components kept their value in advDmg only.
        return (item.part.kind.equals("Uranium")||item.part.kind.equals("MOX"))&&wear(s)>0?1:0;
    }
    @Override public boolean isBarVisible(ItemStack s){return part.limit>0;}
    private float remaining(ItemStack s){
        if(part.limit==0)return 0;
        float progress=Math.clamp((float)wear(s)/part.limit,0f,1f);
        return part.kind.equals("Lithium")||part.kind.equals("Isotope")?progress:1-progress;
    }
    @Override public int getBarWidth(ItemStack s) {
        return Math.round(13*remaining(s));
    }
    @Override public int getBarColor(ItemStack s){return net.minecraft.util.Mth.hsvToRgb(remaining(s)/3,1,1);}
    @Override public void appendHoverText(ItemStack s,TooltipContext c,TooltipDisplay display,Consumer<Component> out,TooltipFlag flags){
        if(part.limit<=0)return;
        out.accept(Component.translatable("ic2.reactoritem.durability").append(" "+(part.limit-wear(s))+"/"+part.limit));
        if(wear(s)>0&&part.kind.equals("HeatStorage")){
            out.accept(Component.translatable("ic2.reactoritem.heatwarning.line1"));
            out.accept(Component.translatable("ic2.reactoritem.heatwarning.line2"));
        }
    }
}
