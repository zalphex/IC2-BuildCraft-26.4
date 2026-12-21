package industry.ic2;

import java.util.*;
import com.mojang.serialization.*;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;

/** A single-input industrial process with ordered outputs. Requirements use the physical
 * machine's units (mB per batch, or mB per tick for the blast furnace). */
public record ProcessRecipe(String machine,Ingredient ingredient,int count,List<ItemStackTemplate> results,
    int duration,int fluid,int heat,int hardness,boolean exact,boolean different,int priority)
    implements ProductionRecipe<SingleRecipeInput> {
    public static final List<String> MACHINES=List.of("blast_furnace","block_cutter","compressor","extractor","macerator",
        "metal_former_cutting","metal_former_extruding","metal_former_rolling","ore_washing_plant","thermal_centrifuge");
    public static final Map<String,RecipeType<ProcessRecipe>> TYPES=ProductionRecipe.types("ic2",MACHINES);
    public static final MapCodec<ProcessRecipe> CODEC=RecordCodecBuilder.<ProcessRecipe>mapCodec(i->i.group(
        Codec.STRING.fieldOf("machine").forGetter(ProcessRecipe::machine),
        Ingredient.CODEC.fieldOf("ingredient").forGetter(ProcessRecipe::ingredient),
        Codec.intRange(1,99).optionalFieldOf("count",1).forGetter(ProcessRecipe::count),
        ItemStackTemplate.CODEC.listOf(1,3).fieldOf("results").forGetter(ProcessRecipe::results),
        Codec.intRange(0,10000000).optionalFieldOf("duration",0).forGetter(ProcessRecipe::duration),
        Codec.intRange(0,8000).optionalFieldOf("fluid",0).forGetter(ProcessRecipe::fluid),
        Codec.intRange(0,5000).optionalFieldOf("heat",0).forGetter(ProcessRecipe::heat),
        Codec.intRange(0,9).optionalFieldOf("hardness",0).forGetter(ProcessRecipe::hardness),
        Codec.BOOL.optionalFieldOf("exact",false).forGetter(ProcessRecipe::exact),
        Codec.BOOL.optionalFieldOf("ignore_same_output",false).forGetter(ProcessRecipe::different),
        Codec.INT.optionalFieldOf("priority",0).forGetter(ProcessRecipe::priority)
    ).apply(i,ProcessRecipe::new)).validate(ProcessRecipe::validate);
    private static final RecipeSerializer<ProcessRecipe> SERIALIZER=ProductionRecipe.serializer(CODEC);
    static void register(IEventBus bus){
        ProductionRecipe.register(bus,"ic2",TYPES,Map.of("processing",SERIALIZER));
    }
    public ProcessRecipe { results=List.copyOf(results); }
    private DataResult<ProcessRecipe> validate(){
        if(!TYPES.containsKey(machine))return DataResult.error(()->"Unknown IC2 machine "+machine);
        int slots=switch(machine){case "blast_furnace"->2;case "thermal_centrifuge","ore_washing_plant"->3;default->1;};
        if(results.size()>slots)return DataResult.error(()->machine+" has only "+slots+" output slots");
        if(machine.equals("blast_furnace")!=(duration>0)||duration*(long)fluid>Integer.MAX_VALUE)
            return DataResult.error(()->"Only blast_furnace requires a positive duration and total air must fit in an int");
        if(fluid>0&&!machine.equals("blast_furnace")&&!machine.equals("ore_washing_plant")||
            heat>0&&!machine.equals("thermal_centrifuge")||hardness>0&&!machine.equals("block_cutter"))
            return DataResult.error(()->"Requirement does not apply to "+machine);
        if(ingredient.getCustomIngredient() instanceof FluidPortion&&(!machine.equals("compressor")||count!=1))
            return DataResult.error(()->"A fluid portion needs the compressor's empty-container slot");
        return DataResult.success(this);
    }
    public List<ItemStack> samples(Level level){
        return ingredient.display().resolveForStacks(SlotDisplayContext.fromLevel(level)).stream()
            .filter(s->!s.isEmpty()).map(s->s.copyWithCount(count)).toList();
    }
    boolean accepts(ItemStack input){
        return !input.isEmpty()&&(!exact||Stacks.fluid(input).isEmpty())&&
            (!different||!input.is(results.getFirst().item().value()))&&ingredient.test(input);
    }
    @Override public boolean matches(SingleRecipeInput input,Level level){
        return input.item().getCount()>=count&&accepts(input.item());
    }
    @Override public ItemStack assemble(SingleRecipeInput input){return results.getFirst().create();}
    @Override public RecipeSerializer<ProcessRecipe> getSerializer(){return SERIALIZER;}
    @Override public RecipeType<ProcessRecipe> getType(){return TYPES.get(machine);}
}
