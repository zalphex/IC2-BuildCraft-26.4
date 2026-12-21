package industry.ic2;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.crafting.ICustomIngredient;
import net.neoforged.neoforge.common.crafting.IngredientType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** A bucketful from a compatible vessel. This predicate runs at the actual
 * ingredient position, including in shapeless recipes containing two liquids. */
public record FluidPortion(String fluid) implements ICustomIngredient {
    private static final MapCodec<FluidPortion> CODEC=Codec.STRING.fieldOf("fluid").xmap(FluidPortion::new,FluidPortion::fluid);
    private static final IngredientType<FluidPortion> TYPE=new IngredientType<>(CODEC);
    private static final Map<String,List<ItemStack>> SAMPLES=new ConcurrentHashMap<>();
    static void register(IEventBus bus){
        var register=DeferredRegister.create(NeoForgeRegistries.Keys.INGREDIENT_TYPES,"ic2");
        register.register("fluid",()->TYPE);
        register.register("circuit",()->Circuit.TYPE);
        register.register(bus);
    }
    @Override public IngredientType<?> getType(){return TYPE;}
    @Override public boolean isSimple(){return false;}
    @Override public boolean test(ItemStack s){
        var move=Vessels.drain(s,fluid::equals,1000);
        return move!=null&&move.amount()==1000;
    }
    private static List<ItemStack> discover(String fluid){
        List<ItemStack> result=new ArrayList<>();
        ItemStack bucket=switch(fluid){
            case "minecraft:water"->new ItemStack(Items.WATER_BUCKET);
            case "minecraft:lava"->new ItemStack(Items.LAVA_BUCKET);
            case "ic2:milk"->new ItemStack(Items.MILK_BUCKET);
            default->FluidCatalog.bucket(fluid);
        };
        if(!bucket.isEmpty())result.add(bucket);
        if(IC2Profile.classic()&&ClassicCell.accepts(fluid))result.add(ClassicCell.filledCell(fluid));
        else result.add(Stacks.filled(fluid,1000));
        for(var item:BuiltInRegistries.ITEM){
            if(item==Items.AIR||item instanceof ClassicCell||item instanceof FluidCell||item instanceof BucketItem||item==Items.MILK_BUCKET)continue;
            var move=Vessels.fill(new ItemStack(item),fluid,1000);
            if(move!=null&&move.amount()==1000&&!move.result().isEmpty()&&result.stream().noneMatch(s->ItemStack.isSameItemSameComponents(s,move.result())))
                result.add(move.result());
        }
        return List.copyOf(result);
    }
    private List<ItemStack> samples(){return SAMPLES.computeIfAbsent(fluid,FluidPortion::discover);}
    @Override public Stream<Holder<Item>> items(){return samples().stream().map(ItemStack::typeHolder).distinct();}
    @Override public SlotDisplay display(){
        var values=new ArrayList<SlotDisplay>();
        for(var s:samples()){
            var after=Vessels.drain(s,fluid::equals,1000);
            if(after==null||after.amount()!=1000)continue;
            SlotDisplay slot=new SlotDisplay.ItemStackSlotDisplay(ItemStackTemplate.fromNonEmptyStack(s,1));
            if(!after.result().isEmpty())slot=new SlotDisplay.WithRemainder(slot,
                new SlotDisplay.ItemStackSlotDisplay(ItemStackTemplate.fromNonEmptyStack(after.result(),1)));
            values.add(slot);
        }
        return new SlotDisplay.Composite(List.copyOf(values));
    }
}
