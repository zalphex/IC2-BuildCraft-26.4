package industry.ic2;

import java.util.stream.Stream;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.*;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.common.crafting.ICustomIngredient;
import net.neoforged.neoforge.common.crafting.IngredientType;

/** The recipe's decision about circuit alternatives belongs to the loading server.
 * Both bits are transmitted even when the client's own configuration differs. */
record Circuit(boolean advanced,boolean strict) implements ICustomIngredient {
    private static final MapCodec<Circuit> CODEC=Codec.BOOL.fieldOf("advanced")
        .xmap(value->new Circuit(value,Balance.recipeReady()&&Balance.STRICT_CIRCUITS.get()),Circuit::advanced);
    static final IngredientType<Circuit> TYPE=new IngredientType<>(CODEC,ByteBufCodecs.BYTE.map(
        bits->new Circuit((bits&1)!=0,(bits&2)!=0),c->(byte)((c.advanced?1:0)|(c.strict?2:0))));
    private static final TagKey<Item> BASIC=tag("basic"),HIGH=tag("advanced");
    private static TagKey<Item> tag(String type){
        return TagKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("ic2","dictionary/circuit_"+type));
    }
    private Item item(){return Stacks.ic(advanced?"advanced_circuit":"circuit");}
    @Override public IngredientType<?> getType(){return TYPE;}
    @Override public boolean isSimple(){return true;}
    @Override public boolean test(ItemStack s){return strict?s.is(item()):s.is(advanced?HIGH:BASIC);}
    @Override public Stream<Holder<Item>> items(){
        if(strict)return Stream.of(item().builtInRegistryHolder());
        return BuiltInRegistries.ITEM.get(advanced?HIGH:BASIC).stream().flatMap(v->v.stream());
    }
}
