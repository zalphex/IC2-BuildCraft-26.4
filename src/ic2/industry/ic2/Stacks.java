package industry.ic2;

import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;

/** Conversions shared by the IC2 machine tables, the workbench, and transport. */
public final class Stacks {
    private Stacks() {}
    public static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.parse(name)).orElseThrow(()->new IllegalArgumentException("Unregistered "+name));
    }
    public static Item ic(String name) {return item("ic2:"+name);}
    public static String id(ItemStack stack) {return stack.isEmpty()?"":BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();}
    public static String path(ItemStack stack) {return stack.isEmpty()?"":BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();}
    public static ItemStack of(String name,int count) {
        int f=name.indexOf('!');
        return f<0 ? new ItemStack(item(name),count) : filled(name.substring(f+1),1000).copyWithCount(count);
    }
    public static ItemStack of(String name){return of(name,1);}
    public static CompoundTag data(ItemInstance s) {return s.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();}
    public static void update(ItemStack s,java.util.function.Consumer<CompoundTag> fn) {
        CustomData.update(DataComponents.CUSTOM_DATA,s,fn);
        if(s.getItem() instanceof Equipment.ToolItem tool&&tool.id.equals("filled_fuel_can")){
            int amount=Math.clamp(2L*data(s).getIntOr("value",0),0,Integer.MAX_VALUE);
            if(amount==0)s.remove(DataComponents.COOKING_FUEL);
            else s.set(DataComponents.COOKING_FUEL,Equipment.fuel(amount));
        }
    }
    public static void model(ItemStack s,String name) {
        if(name.isEmpty())s.remove(DataComponents.CUSTOM_MODEL_DATA);
        else s.set(DataComponents.CUSTOM_MODEL_DATA,new CustomModelData(List.of(),List.of(),List.of(name),List.of()));
    }
    public static void active(ItemStack s,boolean active) {
        if(!active)s.remove(DataComponents.CUSTOM_MODEL_DATA);
        else s.set(DataComponents.CUSTOM_MODEL_DATA,new CustomModelData(List.of(),List.of(true),List.of(),List.of()));
    }
    public static boolean flag(ItemStack s,String key) {return data(s).getBooleanOr(key,false);}
    public static String fluid(ItemStack s) {
        if(s.getItem() instanceof ClassicCell c)return c.liquid;
        if(s.isEmpty())return "";
        if(s.is(Items.WATER_BUCKET))return "minecraft:water";
        if(s.is(Items.LAVA_BUCKET))return "minecraft:lava";
        if(s.is(Items.MILK_BUCKET))return "ic2:milk";
        if(s.getItem() instanceof BucketItem)return FluidCatalog.vessel(s);
        return data(s).getStringOr("ic2_fluid","");
    }
    public static int volume(ItemStack s) {
        if(s.getItem() instanceof ClassicCell c)return c.liquid.isEmpty()?0:1000;
        if(s.isEmpty())return 0;
        if(s.is(Items.WATER_BUCKET)||s.is(Items.LAVA_BUCKET)||s.is(Items.MILK_BUCKET))return 1000;
        if(!FluidCatalog.vessel(s).isEmpty())return 1000;
        return Math.max(0,data(s).getIntOr("ic2_amount",0));
    }
    public static ItemStack filled(String fluid,int amount) {
        ItemStack cell=new ItemStack(ic("fluid_cell"));
        fillCell(cell,fluid,amount);
        return cell;
    }
    public static void fillCell(ItemStack cell,String fluid,int amount) {
        if(amount<=0||fluid.isEmpty()){
            update(cell,t->{t.remove("ic2_fluid");t.remove("ic2_amount");});
            if(cell.getItem() instanceof FluidCell)cell.remove(DataComponents.COOKING_FUEL);
            model(cell,"");
            return;
        }
        if(amount>FluidGear.limit(cell)||!FluidGear.accepts(cell,fluid))throw new IllegalArgumentException("Fluid incompatible with "+id(cell));
        update(cell,t->{t.putString("ic2_fluid",fluid);t.putInt("ic2_amount",amount);});
        if(cell.getItem() instanceof FluidCell){
            model(cell,fluid);
            if(fluid.equals("minecraft:lava"))cell.set(DataComponents.COOKING_FUEL,Equipment.fuel(20*amount));
            else cell.remove(DataComponents.COOKING_FUEL);
        }
    }
    /** A transactional, single-container preview. Never changes the creative tab sample. */
    public static ItemStack fillExample(ItemStack in,String fluid,int amount){
        if(in.isEmpty()||amount<=0||fluid.isEmpty())return ItemStack.EMPTY;
        var moved=Vessels.fill(in.copyWithCount(1),fluid,amount);
        return moved==null?ItemStack.EMPTY:moved.result();
    }
    public static ItemStack vessel(ItemStack in,String fluid) {
        if(in.is(ic("empty_cell")))return ClassicCell.filledCell(fluid);
        if(in.is(ic("fluid_cell")))return filled(fluid,1000);
        if(in.getItem() instanceof FluidGear&&volume(in)==0)return FluidGear.with(in,fluid,1000);
        if(!in.is(Items.BUCKET))return ItemStack.EMPTY;
        return switch(fluid) {
            case "minecraft:water" -> new ItemStack(Items.WATER_BUCKET);
            case "minecraft:lava" -> new ItemStack(Items.LAVA_BUCKET);
            case "ic2:milk" -> new ItemStack(Items.MILK_BUCKET);
            default -> FluidCatalog.bucket(fluid);
        };
    }
    public static ItemStack emptied(ItemStack s) {
        if(s.getItem() instanceof ClassicCell c&&!c.liquid.isEmpty())return of("ic2:empty_cell");
        if(s.is(ic("fluid_cell")))return new ItemStack(ic("fluid_cell"));
        if(s.getItem() instanceof FluidGear gear)return FluidGear.with(s,gear.liquid,0);
        if(s.is(Items.WATER_BUCKET)||s.is(Items.LAVA_BUCKET)||s.is(Items.MILK_BUCKET))return new ItemStack(Items.BUCKET);
        if(!FluidCatalog.vessel(s).isEmpty())return new ItemStack(Items.BUCKET);
        return ItemStack.EMPTY;
    }
    public static boolean matches(ItemStack s,String key) {
        if (s.isEmpty())return false;
        if (key.charAt(0)=='#')return s.is(TagKey.create(Registries.ITEM,Identifier.parse(key.substring(1))));
        if (key.charAt(0)=='^')return volume(s)>=1000 && fluid(s).equals(key.substring(1));
        int pos=key.indexOf('!');
        return pos>0 ? id(s).equals(key.substring(0,pos)) && fluid(s).equals(key.substring(pos+1)) && volume(s)==1000 : id(s).equals(key);
    }
    public static int stored(ItemStack s) {
        return Charge.get(s);
    }
    public static void charge(ItemStack s,long eu) {
        Charge.set(s,eu);
    }
}
