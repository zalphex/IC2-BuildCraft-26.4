package industry.ic2;

import java.util.*;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Non-book recipes shared with the client via NeoForge's recipe synchronization.
 * Never reuse the client connection's data in server-side machines. */
public interface ProductionRecipe<I extends RecipeInput> extends Recipe<I> {
    @Override default boolean isSpecial(){return true;}
    @Override default boolean showNotification(){return false;}
    @Override default String group(){return "";}
    @Override default PlacementInfo placementInfo(){return PlacementInfo.NOT_PLACEABLE;}
    @Override default RecipeBookCategory recipeBookCategory(){return RecipeBookCategories.CRAFTING_MISC;}

    static <T extends Recipe<?>> RecipeSerializer<T> serializer(MapCodec<T> codec){
        return new RecipeSerializer<>(codec,ByteBufCodecs.fromCodecWithRegistries(codec.codec()));
    }
    static <T extends Recipe<?>> Map<String,RecipeType<T>> types(String namespace,List<String> names){
        var result=new LinkedHashMap<String,RecipeType<T>>();
        for(var name:names)result.put(name,RecipeType.simple(Identifier.fromNamespaceAndPath(namespace,name)));
        return Collections.unmodifiableMap(result);
    }
    static void register(IEventBus bus,String namespace,Map<String,? extends RecipeType<?>> machines,
        Map<String,? extends RecipeSerializer<?>> serializers){
        var typeRegistry=DeferredRegister.create(Registries.RECIPE_TYPE,namespace);
        machines.forEach((name,instance)->typeRegistry.register(name,()->instance));
        typeRegistry.register(bus);
        var codecs=DeferredRegister.create(Registries.RECIPE_SERIALIZER,namespace);
        serializers.forEach((name,instance)->codecs.register(name,()->instance));
        codecs.register(bus);
        List<RecipeType<?>> synchronizedTypes=List.copyOf(machines.values());
        NeoForge.EVENT_BUS.addListener((OnDatapackSyncEvent e)->e.sendRecipes(synchronizedTypes));
    }

    final class Client {
        private Client(){}
        private static volatile RecipeMap recipes=RecipeMap.EMPTY;
        public static void update(RecipeMap incoming){recipes=incoming;}
        public static RecipeMap current(){return recipes;}
    }
}
