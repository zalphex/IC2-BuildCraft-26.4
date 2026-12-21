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
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import java.util.concurrent.ConcurrentHashMap;

/** Two rows of nine examples. The legacy ore dictionary categories now come from common item tags. */
public final class StockList {
    private StockList(){}
    public static boolean matches(ItemStack a,ItemStack b){
        if(a.isEmpty()||b.isEmpty())return false;
        if(a.is(item("list")))return matchList(a,b);
        if(b.is(item("list")))return matchList(b,a);
        return same(a,b,false);
    }
    private static boolean same(ItemStack a,ItemStack b,boolean precise){
        if(!a.is(b.getItem())){
            if(precise||!Upgrade.group(a,b)||Upgrade.meta(a)!=Upgrade.meta(b))return false;
            // BuildCraft's special IC2 cable predicate checks insulation even when NBT is off.
            return !(a.getItem() instanceof BlockItem i&&i.getBlock() instanceof Conduit);
        }
        if(precise)return a.getDamageValue()==b.getDamageValue()&&(a.getComponentsPatch().isEmpty()||ItemStack.isSameItemSameComponents(a,b));
        return !(a.getItem() instanceof Brush.PipeItem)||Brush.color(a)==Brush.color(b);
    }
    public static String fluid(ItemStack s){
        if(s.isEmpty())return "";
        String known=s.getItem() instanceof Shard?Shard.fluid(s):Stacks.fluid(s);
        if(!known.isEmpty())return known;
        return Transport.id(resource(s));
    }
    public static String label(ItemStack list){return Stacks.data(list).getStringOr("label","");}
    public static void label(ItemStack list,String raw){
        StringBuilder text=new StringBuilder(32);
        raw.codePoints().filter(c->c!='§'&&!Character.isISOControl(c)).limit(32).forEach(n->{
            if(text.length()+Character.charCount(n)<=32)text.appendCodePoint(n);
        });
        Stacks.update(list,t->{if(text.isEmpty())t.remove("label");else t.putString("label",text.toString());});
    }
    public static int flags(ItemStack list,int row){return Stacks.data(list).getIntOr("Options"+row,0)&7;}
    public static void write(ItemStack list,List<ItemStack> patterns,int flags1,int flags2){
        NonNullList<ItemStack> slots=NonNullList.withSize(18,ItemStack.EMPTY);
        for(int i=0;i<18;i++){
            int flags=i<9?flags1:flags2;
            if((flags&6)!=0&&i%9!=0||i>=patterns.size())continue;
            var s=patterns.get(i);
            if(!s.isEmpty()&&!s.is(item("list")))slots.set(i,s.copyWithCount(1));
        }
        Upgrade.patterns(list,slots);
        Stacks.active(list,slots.stream().anyMatch(s->!s.isEmpty()));
        Stacks.update(list,tag->{
            if((flags1&7)==0)tag.remove("Options0");else tag.putInt("Options0",flags1&7);
            if((flags2&7)==0)tag.remove("Options1");else tag.putInt("Options1",flags2&7);
        });
    }
    private static boolean matchList(ItemStack list,ItemStack target){
        var slots=Upgrade.patternContents(list);
        var tag=Stacks.data(list);
        return rows(i->i<slots.getSlots()?slots.getTemplateInSlot(i).map(ItemStackTemplate::create).orElse(ItemStack.EMPTY):ItemStack.EMPTY,tag.getIntOr("Options0",0),tag.getIntOr("Options1",0),target);
    }
    static boolean rows(java.util.function.IntFunction<ItemStack> slots,int upper,int lower,ItemStack target){
        for(int row=0;row<2;row++){
            int f=row==0?upper:lower;
            if((f&6)!=0){
                var example=slots.apply(9*row);
                if(!example.isEmpty()&&category(example,target,f))return true;
            }else for(int i=9*row;i<9*(row+1);i++){
                var sample=slots.apply(i);
                if(!sample.isEmpty()&&same(sample,target,(f&1)!=0))return true;
            }
        }
        return false;
    }
    private static FluidResource resource(ItemStack stack){
        if(stack.isEmpty())return FluidResource.EMPTY;
        var found=FluidUtil.getFirstStackContained(stack);
        if(!found.isEmpty())return FluidResource.of(found);
        return Transport.fluid(Stacks.fluid(stack));
    }
    private record Ore(String type,String material){}
    private record Traits(Set<Ore> ores,Set<String> tools){}
    private static volatile Map<Item,Traits> traits=new ConcurrentHashMap<>();
    static void invalidate(){traits=new ConcurrentHashMap<>();}
    private static Traits traits(ItemStack s){
        return traits.computeIfAbsent(s.getItem(),item->new Traits(ores(s),tools(s)));
    }
    private static final String[] PREFIX={"dust","ingot","plate","gear","nugget","gem","ore","block","rod","casing","wire"};
    private static Set<Ore> ores(ItemStack s){
        var out=new HashSet<Ore>();
        s.typeHolder().tags().map(t->t.location()).filter(id->id.getNamespace().equals("c")).forEach(id->{
            var path=id.getPath();int j=path.indexOf('/');
            if(j<=0)return;
            String category=path.substring(0,j);
            // Common metadata such as an ore's host rock or its drop rate is not a material.
            switch(category){
                case "tools","enchantables","ore_rates","ores_in_ground","player_workstations","villager_workstations","armors","foods","drinks","dyed" -> {}
                default -> out.add(new Ore(category,path.substring(j+1)));
            }
        });
        if(out.isEmpty()){
            var name=Stacks.path(s);
            for(String type:PREFIX){
                if(name.endsWith("_"+type))out.add(new Ore(type+"s",name.substring(0,name.length()-1-type.length())));
            }
        }
        return out;
    }
    private static Set<String> tools(ItemStack s){
        var tags=new HashSet<String>();
        for(String tool:List.of("pickaxes","axes","hoes","shovels","swords","spears"))if(Stacks.matches(s,"#minecraft:"+tool))tags.add(tool);
        s.typeHolder().tags().map(t->t.location()).filter(id->id.getNamespace().equals("c")&&id.getPath().startsWith("tools/"))
            .forEach(id->tags.add(switch(id.getPath()){
                case "tools/wrench"->"wrenches";
                case "tools/shear"->"shears";
                case "tools/mining_tool"->"pickaxes";
                default->id.getPath().substring(6);
            }));
        // NeoForge groups swords, axes, spears, maces and tridents under melee_weapon.
        // Old Forge reported individual tool classes, so keep only the specific family.
        if(tags.size()>1)tags.remove("melee_weapon");
        if(tags.size()>1)tags.remove("ranged_weapon");
        if(s.is(Items.SHEARS))tags.add("shears");
        return tags;
    }
    private static ItemStack container(ItemStack s){
        if(s.is(Items.BUCKET)||s.getItem() instanceof BucketItem||s.is(Items.MILK_BUCKET))return new ItemStack(Items.BUCKET);
        if(s.getItem() instanceof Shard)return new ItemStack(s.getItem());
        if(FluidGear.container(s)){
            var cleared=s.copyWithCount(1);Stacks.fillCell(cleared,"",0);return cleared;
        }
        if(s.getItem() instanceof ClassicCell&&(!Stacks.fluid(s).isEmpty()||s.is(Stacks.ic("empty_cell"))))return Stacks.of("ic2:empty_cell");
        if(Transaction.getLifecycle()==Transaction.Lifecycle.CLOSING)return ItemStack.EMPTY;
        var one=s.copyWithCount(1);
        if(ItemAccess.forStack(one).getCapability(Capabilities.Fluid.ITEM)==null)return ItemStack.EMPTY;
        var slot=new SimpleContainer(one);
        var access=ItemAccess.forHandlerIndexStrict(VanillaContainerWrapper.ofUncached(slot),0);
        var fluids=access.getCapability(Capabilities.Fluid.ITEM);
        if(fluids==null)return ItemStack.EMPTY;
        try(var tx=Transaction.open(Transaction.getCurrentOpenedTransaction())){
            for(int i=0;i<fluids.size();i++){
                var fluid=fluids.getResource(i);if(fluid.isEmpty())continue;
                fluids.extract(i,fluid,Integer.MAX_VALUE,tx);break;
            }
            return access.getResource().toStack();
        }
    }
    /** Display only real creative variants, including filled forms produced by their own handlers. */
    public static List<ItemStack> examples(ItemStack sample,int flags,Iterable<ItemStack> variants){
        if(sample.isEmpty())return List.of();
        String liquid=(flags&6)==4?fluid(sample):"";
        var seen=Collections.newSetFromMap(new IdentityHashMap<Item,Boolean>());
        var result=new ArrayList<ItemStack>();
        seen.add(sample.getItem());
        for(var stack:variants){
            if(stack.isEmpty()||seen.contains(stack.getItem()))continue;
            var option=stack;
            if(!liquid.isEmpty()&&!liquid.equals(fluid(stack))){
                option=Stacks.fillExample(stack,liquid,Math.max(1000,Stacks.volume(sample)));
                if(option.isEmpty()||seen.contains(option.getItem()))continue;
            }
            if(category(sample,option,flags)&&seen.add(option.getItem()))result.add(option);
        }
        return result;
    }
    public static boolean category(ItemStack a,ItemStack b,int f){
        if(a.isEmpty()||b.isEmpty())return false;
        int kind=f&6;
        if(kind==2){
            if(a.has(DataComponents.FOOD)&&b.has(DataComponents.FOOD))return true;
            var chest=a.get(DataComponents.EQUIPPABLE);var slot=b.get(DataComponents.EQUIPPABLE);
            if(chest!=null&&slot!=null&&chest.slot()==slot.slot())return true;
            var t=traits(a).tools;
            if(!t.isEmpty()&&((f&1)!=0?traits(b).tools.equals(t):traits(b).tools.containsAll(t)))return true;
            var empty=container(a);
            if(!empty.isEmpty()&&ItemStack.isSameItemSameComponents(empty,container(b)))return true;
        }
        if(kind==4){
            var held=resource(a);
            if(!held.isEmpty()&&held.equals(resource(b)))return true;
        }
        var left=traits(a).ores;var right=traits(b).ores;
        for(var l:left)for(var r:right){
            if(kind==2&&l.type.equals(r.type)||kind==4&&l.material.equals(r.material)||kind==6&&l.equals(r))return true;
        }
        return kind==2&&left.isEmpty()&&right.isEmpty()&&Upgrade.group(a,b);
    }
}
