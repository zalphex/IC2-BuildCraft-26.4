package industry.ic2;

import java.util.*;
import java.util.function.*;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.*;
import net.minecraft.world.item.context.UseOnContext;
import net.neoforged.neoforge.transfer.item.ItemResource;

public final class Upgrade extends Item {
    private static final Direction[] SIDES=Direction.values();
    private record Row(int count,Set<String> rules) {}
    private record Family(String name,int variant,boolean encoded,ToIntFunction<ItemStack> extra) {}
    private static final Map<String,Row> RULES=new HashMap<>();
    private static final Map<String,Family> FAMILIES=new HashMap<>();
    static {
        for(var r:Content.rows(Upgrade.class,"ic2-upgrades.tsv"))RULES.put(r[0],new Row(Integer.parseInt(r[1]),Set.copyOf(Arrays.asList(r).subList(2,r.length))));
        registerVariants(Content.rows(Upgrade.class,"ic2-variants.tsv"),s->0);
    }
    /** Register flattened item IDs once during mod construction, before handling inventory ticks.
     * Each row stores current ID, 1.12 group, metadata and whether NBT distinguished this variant. */
    public static synchronized void registerVariants(List<String[]> table,ToIntFunction<ItemStack> extra){
        for(var r:table){
            var value=new Family(r[1],Integer.parseInt(r[2]),r[3].equals("1"),extra);
            if(FAMILIES.putIfAbsent(r[0],value)!=null)throw new IllegalStateException("Duplicate legacy item "+r[0]);
        }
    }
    private final String kind,property;
    private final boolean pulling,fluid,advanced,automatic;
    Upgrade(String id,Properties p) {
        super(p);
        kind=id.substring(0,id.length()-8);
        advanced=kind.startsWith("advanced_");pulling=kind.endsWith("pulling");
        fluid=kind.startsWith("fluid_");automatic=pulling||kind.endsWith("ejector");
        property=switch(kind) {
            case "overclocker"->"Processing";
            case "energy_storage"->"EnergyStorage";
            case "transformer"->"Transformer";
            case "redstone_inverter"->"RedstoneSensitive";
            case "remote_interface"->"RemotelyAccessible";
            default->(fluid?"Fluid":"Item")+(pulling?"Consuming":"Producing");
        };
    }
    static int slots(String id){
        var r=RULES.get(id);return r==null?0:r.count;
    }
    static boolean accepts(String machine,ItemStack item){
        if(!(item.getItem() instanceof Upgrade up))return false;
        var r=RULES.get(machine);
        return r!=null&&(r.rules.contains(up.property)||up.kind.equals("overclocker")&&r.rules.contains("Augmentable"));
    }
    public static boolean advanced(ItemStack stack){return stack.getItem() instanceof Upgrade u&&u.advanced;}
    static boolean timed(ItemStack stack){return stack.getItem() instanceof Upgrade u&&u.automatic;}
    public static Direction direction(ItemStack item){
        int n=Stacks.data(item).getIntOr("dir",0)-1;
        return n<0||n>=6?null:SIDES[n];
    }
    public static void direct(ItemStack item,Direction d){
        Stacks.update(item,tag->{if(d==null)tag.remove("dir");else tag.putInt("dir",d.ordinal()+1);});
    }
    private Component description(ItemStack item){
        Direction d=direction(item);
        String side=d==null?"tooltip.upgrade.ejector.anyside":"dir."+(d==Direction.UP?"top":d==Direction.DOWN?"bottom":d.getSerializedName());
        return Component.translatable("ic2.tooltip.upgrade."+(pulling?"pulling":"ejector"),Component.translatable("ic2."+side));
    }
    @Override public InteractionResult use(net.minecraft.world.level.Level world,net.minecraft.world.entity.player.Player p,InteractionHand hand){
        return advanced?Handheld.use(kind,world,p,hand):InteractionResult.PASS;
    }
    @Override public InteractionResult useOn(UseOnContext ctx){
        if(!automatic)return InteractionResult.PASS;
        if(!ctx.getLevel().isClientSide()){
            var item=ctx.getItemInHand();
            direct(item,direction(item)==ctx.getClickedFace()?null:ctx.getClickedFace());
            if(ctx.getPlayer()!=null)ctx.getPlayer().sendOverlayMessage(description(item));
        }
        return InteractionResult.SUCCESS;
    }
    @Override public void appendHoverText(ItemStack s,TooltipContext c,TooltipDisplay display,Consumer<Component> out,TooltipFlag flags){
        int n=s.getCount();String key="ic2.tooltip.upgrade.";
        if(automatic)out.accept(description(s));
        else switch(kind){
            case "overclocker"->{
                var fmt=new java.text.DecimalFormat("0.##");
                out.accept(Component.translatable(key+"overclocker.time",fmt.format(100*Math.pow(0.7,n))));
                out.accept(Component.translatable(key+"overclocker.power",fmt.format(100*Math.pow(1.6,n))));
            }
            case "energy_storage"->out.accept(Component.translatable(key+"storage",10000*n));
            case "redstone_inverter"->out.accept(Component.translatable(key+"redstone"));
            default->out.accept(Component.translatable(key+kind,n));
        }
    }
    public static ItemContainerContents patternContents(ItemStack upgrade){
        return upgrade.getOrDefault(Charge.PATTERNS.get(),ItemContainerContents.EMPTY);
    }
    public static NonNullList<ItemStack> patterns(ItemStack upgrade,int n){
        var list=NonNullList.withSize(n,ItemStack.EMPTY);
        patternContents(upgrade).copyInto(list);
        return list;
    }
    public static void patterns(ItemStack upgrade,List<ItemStack> items){
        if(items.stream().allMatch(ItemStack::isEmpty))upgrade.remove(Charge.PATTERNS.get());
        else upgrade.set(Charge.PATTERNS.get(),ItemContainerContents.fromItems(items));
    }
    private static boolean ignored(DataComponentType<?> type) {
        return type==Charge.EU.get()||type==Charge.WEAR.get()||type==DataComponents.DAMAGE||
            type==DataComponents.MAX_STACK_SIZE||type==DataComponents.CUSTOM_MODEL_DATA;
    }
    private static boolean componentsMatch(ItemStack a,ItemStack b){
        // Compare overrides only. Item names and built-in models now differ for each flattened ID.
        var left=a.getComponentsPatch();var right=b.getComponentsPatch();
        return left.equals(right)||left.forget(Upgrade::ignored).equals(right.forget(Upgrade::ignored));
    }
    public static boolean same(ItemStack a,ItemStack b){
        return !a.isEmpty()&&!b.isEmpty()&&a.is(b.getItem())&&componentsMatch(a,b);
    }
    public static int meta(ItemStack item) {
        if(item.getItem() instanceof ComponentItem component&&component.part.limit()>0)return ComponentItem.metadata(item,component);
        var f=FAMILIES.get(Stacks.id(item));return f==null?item.getDamageValue():f.variant+f.extra.applyAsInt(item);
    }
    public static boolean group(ItemStack a,ItemStack b) {
        if(a.is(b.getItem()))return true;
        var left=FAMILIES.get(Stacks.id(a));var right=FAMILIES.get(Stacks.id(b));
        return left!=null&&right!=null&&left.name.equals(right.name);
    }
    private static boolean compare(int a,int op,int b) {
        return switch(op){case 0->a<=b;case 1->a<b;case 2->a>b;case 3->a>=b;default->false;};
    }
    public record Setting(int type,int left,int op,int right,int op2) {
        static Setting read(CompoundTag t,String key){
            return new Setting(t.getIntOr(key,0),t.getIntOr(key+"Min",0),t.getIntOr(key+"Op",1),t.getIntOr(key+"Max",0),t.getIntOr(key+"Op2",1));
        }
        public void save(CompoundTag t,String key){
            t.putInt(key,type);t.putInt(key+"Min",left);t.putInt(key+"Op",op);t.putInt(key+"Max",right);t.putInt(key+"Op2",op2);
        }
        boolean test(int n){return type<2||compare(left,op,n)&&(type==2||compare(n,op2,right));}
    }
    public static Predicate<ItemResource> predicate(ItemStack upgrade) {
        if(!advanced(upgrade))return r->true;
        var data=Stacks.data(upgrade);
        var meta=Setting.read(data,"meta");var energy=Setting.read(data,"energy");
        int nbt=data.getIntOr("nbt",0);
        var filters=patterns(upgrade,9).stream().filter(s->!s.isEmpty()).toList();
        return r->{
            ItemStack item=r.toStack();
            if(!meta.test(meta(item))||energy.type>0&&(Charge.spec(item)==null||!energy.test(Charge.get(item))))return false;
            for(var f:filters){
                if(!group(item,f)||meta.type==1&&meta(item)!=meta(f))continue;
                if(energy.type==1&&(Charge.spec(f)==null||Charge.get(f)!=Charge.get(item)))continue;
                if(nbt!=0&&!f.is(item.getItem())&&FAMILIES.get(Stacks.id(f)).encoded)continue;
                if(nbt==1&&!componentsMatch(f,item)||nbt==2&&!f.getComponentsPatch().equals(item.getComponentsPatch()))continue;
                return true;
            }
            return filters.isEmpty()&&meta.type>=2&&energy.type>=2;
        };
    }
    static final class Operation {
        private final Direction side;
        private final boolean pulling,fluid;
        private final Predicate<ItemResource> filter;
        private final int amount;
        Operation(ItemStack stack) {
            var up=(Upgrade)stack.getItem();side=direction(stack);
            pulling=up.pulling;fluid=up.fluid;filter=predicate(stack);
            amount=(fluid?50:1)<<(Math.min(4,stack.getCount()-1)*2);
        }
        // Empty outbound inventories are common. Avoid querying a neighbouring
        // capability or creating a transaction when this side has no source.
        private boolean available(IndustrialMachine machine,Direction d){
            if(pulling)return true;
            if(fluid){
                var source=machine.fluidEndpoint();
                if(source!=null)for(int i=0;i<source.tanks.size();i++)
                    if(source.tank(i).amount()>0&&source.mayDrain(i,d))return true;
            }else{
                var source=machine.inventoryEndpoint();
                if(source!=null)for(int slot:source.getSlotsForFace(d)){
                    var s=source.getItem(slot);
                    if(!s.isEmpty()&&source.canTakeItemThroughFace(slot,s,d))return true;
                }
            }
            return false;
        }
        boolean apply(IndustrialMachine machine,ServerLevel world){
            boolean changed=false;
            for(var d:SIDES) {
                if(side!=null&&side!=d||!available(machine,d))continue;
                var pos=machine.getBlockPos().relative(d);
                if(fluid){
                    var other=Transport.fluids(world,pos,d.getOpposite());
                    if(other==null)continue;
                    var self=machine.fluidHandler(d);
                    changed|=Transport.moveFluid(pulling?other:self,pulling?self:other,f->true,amount)>0;
                }else {
                    var other=Transport.items(world,pos,d.getOpposite());
                    if(other==null)continue;
                    var self=machine.itemHandler(d);
                    changed|=Transport.moveItems(pulling?other:self,pulling?self:other,filter,amount)>0;
                }
            }
            return changed;
        }
    }
}
