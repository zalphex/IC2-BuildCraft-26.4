package industry.ic2;

import java.util.*;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** AdvRecipe and AdvShapelessRecipe share the vanilla pattern codec but conserve EU and account for containers. */
public final class AdvancedRecipe implements CraftingRecipe {
    private static final RecipeSerializer<AdvancedRecipe> SHAPED=serializer(ShapedRecipe.class,ShapedRecipe.MAP_CODEC,ShapedRecipe.STREAM_CODEC);
    private static final RecipeSerializer<AdvancedRecipe> SHAPELESS=serializer(ShapelessRecipe.class,ShapelessRecipe.MAP_CODEC,ShapelessRecipe.STREAM_CODEC);
    private static final RecipeSerializer<Dynamic> DYNAMIC=new RecipeSerializer<>(MapCodec.unit(Dynamic.INSTANCE),StreamCodec.unit(Dynamic.INSTANCE));
    private static <R extends CraftingRecipe> RecipeSerializer<AdvancedRecipe> serializer(Class<R> type,MapCodec<R> codec,StreamCodec<RegistryFriendlyByteBuf,R> network) {
        return new RecipeSerializer<>(RecordCodecBuilder.mapCodec(instance->instance.group(
            codec.forGetter((AdvancedRecipe a)->type.cast(a.base)),
            Codec.STRING.optionalFieldOf("rules","").forGetter((AdvancedRecipe a)->a.encoded)
        ).apply(instance,AdvancedRecipe::new)),
            StreamCodec.composite(network,(AdvancedRecipe a)->type.cast(a.base),ByteBufCodecs.STRING_UTF8,(AdvancedRecipe a)->a.encoded,AdvancedRecipe::new));
    }
    static void register(IEventBus bus) {
        FluidPortion.register(bus);
        var recipes=DeferredRegister.create(Registries.RECIPE_SERIALIZER,"ic2");
        recipes.register("advanced_shaped",()->SHAPED);
        recipes.register("advanced_shapeless",()->SHAPELESS);
        recipes.register("special",()->DYNAMIC);
        recipes.register(bus);
    }
    private final CraftingRecipe base;
    private final String encoded;
    public interface Origin {int ic2$getOrigin();}
    private int fixed,mirrored;
    private static int mask(CraftingInput grid){
        int origin=((Origin)grid).ic2$getOrigin()-1;
        if(origin<0)return 0;
        int bits=0;
        for(int y=0;y<grid.height();y++)for(int x=0;x<grid.width();x++)
            if(!grid.getItem(x,y).isEmpty())bits|=1<<(8-origin-y*3-x);
        return bits;
    }
    private final List<String> rules;
    private AdvancedRecipe(CraftingRecipe base,String rules) {
        this.base=base;encoded=rules;
        this.rules=rules.isEmpty()?List.of():List.of(rules.split(","));
        for(String flag:this.rules)if(flag.startsWith("fixed=")){
            String pattern=flag.substring(6);
            if(!pattern.matches("[01]{9}"))throw new IllegalArgumentException("Invalid fixed grid");
            fixed=Integer.parseInt(pattern,2);
            mirrored=((fixed&0b100100100)>>2)|(fixed&0b010010010)|((fixed&0b001001001)<<2);
        }
    }
    @Override public boolean matches(CraftingInput input,Level level) {
        if(!base.matches(input,level))return false;
        if(rules.isEmpty())return true;
        if(fixed!=0){int shape=mask(input);if(shape!=fixed&&shape!=mirrored)return false;}
        Map<String,Integer> fluids=null;
        for(String rule:rules)if(rule.startsWith("fluid=")) {
            if(fluids==null)fluids=new HashMap<>();
            fluids.merge(rule.substring(6),1,Integer::sum);
        }
        for(int i=0;i<input.size();i++) {
            var s=input.getItem(i);
            if(s.isEmpty())continue;
            if((s.isDamaged() || ComponentItem.wear(s)>0) && rules.contains("fresh="+Stacks.id(s)))return false;
            if(s.is(Stacks.ic("fluid_cell")) && rules.contains("empty") && Stacks.volume(s)>0 && fluids==null)return false;
            if(fluids!=null && Stacks.volume(s)>=1000) {
                String f=Stacks.fluid(s);
                int n=fluids.getOrDefault(f,0);
                if(n>0)fluids.put(f,n-1);
                else if(s.is(Stacks.ic("fluid_cell")))return false;
            }
        }
        return fluids==null || fluids.values().stream().allMatch(n->n==0);
    }
    @Override public ItemStack assemble(CraftingInput input) {
        var out=base.assemble(input);
        if(out.getItem() instanceof Equipment.Cell) {
            long sum=0;
            for(int i=0;i<input.size();i++)sum+=Stacks.stored(input.getItem(i));
            Stacks.charge(out,sum);
        }
        if(Stacks.path(out).startsWith("quantum_")) {
            for(int i=0;i<input.size();i++){
                var component=input.getItem(i).get(DataComponents.DYED_COLOR);
                if(component!=null){out.set(DataComponents.DYED_COLOR,component);break;}
            }
        }
        return out;
    }
    @Override public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        if(rules.contains("consuming"))return NonNullList.withSize(input.size(),ItemStack.EMPTY);
        var left=base.getRemainingItems(input);
        for(int i=0;i<input.size();i++) {
            ItemStack s=input.getItem(i);
            if(s.isEmpty())continue;
            if(s.is(Stacks.ic("fluid_cell")) && Stacks.volume(s)>0)left.set(i,Stacks.emptied(s));
            else for(var rule:rules)if(rule.startsWith("drain=")){
                var op=Vessels.drain(s,rule.substring(6)::equals,1000);
                if(op!=null&&op.amount()==1000){left.set(i,op.result());break;}
            }
        }
        return left;
    }
    @Override public RecipeSerializer<AdvancedRecipe> getSerializer(){return base instanceof ShapedRecipe?SHAPED:SHAPELESS;}
    @Override public boolean isSpecial(){return rules.contains("hidden")&&(!Balance.recipeReady()||Balance.HIDE_SECRETS.get());}
    @Override public String group(){return base.group();}
    @Override public boolean showNotification(){return base.showNotification() && !isSpecial();}
    @Override public CraftingBookCategory category(){return base.category();}
    @Override public PlacementInfo placementInfo(){return base.placementInfo();}
    public List<RecipeDisplay> originalDisplays(){return base.display();}
    public List<String> constraints(){return rules;}
    @Override public List<RecipeDisplay> display(){return isSpecial()?List.of():base.display();}

    static final class Dynamic extends CustomRecipe {
        static final Dynamic INSTANCE=new Dynamic();
        @Override public RecipeSerializer<Dynamic> getSerializer(){return DYNAMIC;}
        @Override public boolean matches(CraftingInput input,Level level){return !assemble(input).isEmpty();}
        @Override public ItemStack assemble(CraftingInput input) {
            int redstone=0,lapis=0,plate=0,parts=0,pellets=0;
            ItemStack sprayer=ItemStack.EMPTY;
            ItemStack pack=ItemStack.EMPTY,gear=ItemStack.EMPTY,cond=ItemStack.EMPTY;
            List<DyeColor> dyes=new ArrayList<>();
            for(int i=0;i<input.size();i++) {
                ItemStack s=input.getItem(i);
                if(s.isEmpty())continue;
                parts++;
                if(s.is(Items.REDSTONE))redstone++;
                else if(IC2Profile.classic()&&s.is(Stacks.ic("pellet")))pellets++;
                else if(s.getItem() instanceof ClassicFoam&&s.is(Stacks.ic("foam_sprayer"))&&sprayer.isEmpty())sprayer=s;
                else if(s.is(Items.LAPIS_LAZULI)){lapis++;dyes.add(DyeColor.BLUE);}
                else if(s.is(Stacks.ic("jetpack_attachment_plate")))plate++;
                else if(s.is(Stacks.ic("jetpack_electric")) && pack.isEmpty())pack=s;
                else if((s.is(Stacks.ic("rsh_condensator"))||s.is(Stacks.ic("lzh_condensator"))) && cond.isEmpty())cond=s;
                else if(s.get(DataComponents.DYE)!=null)dyes.add(s.get(DataComponents.DYE));
                else if(s.is(Items.BONE_MEAL))dyes.add(DyeColor.WHITE);
                else if(s.is(Items.COCOA_BEANS))dyes.add(DyeColor.BROWN);
                else if(s.is(Items.INK_SAC))dyes.add(DyeColor.BLACK);
                else if(gear.isEmpty() && s.has(DataComponents.EQUIPPABLE))gear=s;
                else return ItemStack.EMPTY;
            }
            if(parts<2)return ItemStack.EMPTY;
            if(!sprayer.isEmpty()&&pellets==parts-1){
                var filled=sprayer.copyWithCount(1);
                ClassicFoam.store(filled,ClassicFoam.contents(filled)+100*pellets);
                return filled;
            }
            if(!cond.isEmpty()&&redstone+lapis==parts-1&&ComponentItem.wear(cond)>0) {
                boolean lzh=cond.is(Stacks.ic("lzh_condensator"));
                if((lapis>0 && !lzh)||lapis>0&&redstone>0)return ItemStack.EMPTY;
                ItemStack copy=cond.copyWithCount(1);
                ComponentItem.wear(copy,Math.max(0,ComponentItem.wear(copy)-redstone*(lzh?5000:10000)-lapis*40000));
                return copy;
            }
            if(gear.isEmpty())return ItemStack.EMPTY;
            if(!IC2Profile.classic()&&parts==3&&plate==1&&!pack.isEmpty()&&gear.get(DataComponents.EQUIPPABLE).slot()==EquipmentSlot.CHEST
                    && !gear.is(Stacks.ic("jetpack"))&&!gear.is(Stacks.ic("jetpack_electric"))
                    && !Stacks.flag(gear,"ic2_jetpack")&&!gear.is(Stacks.ic("quantum_chestplate"))
                    && !IngredientNames.ids(Balance.NO_PACK).contains(Stacks.id(gear))) {
                ItemStack out=gear.copyWithCount(1);
                Stacks.update(out,t->t.putBoolean("ic2_jetpack",true));
                Stacks.charge(out,(long)Stacks.stored(gear)+Stacks.stored(pack));
                return out;
            }
            if(!IC2Profile.classic() && dyes.size()==parts-1 && Stacks.id(gear).startsWith("ic2:quantum_")){
                var out=gear.copyWithCount(1);
                out.set(DataComponents.DYED_COLOR,DyedItemColor.applyDyes(gear.get(DataComponents.DYED_COLOR),dyes));
                return out;
            }
            return ItemStack.EMPTY;
        }
    }
}
