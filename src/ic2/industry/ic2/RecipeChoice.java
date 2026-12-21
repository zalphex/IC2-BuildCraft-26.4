package industry.ic2;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** A client may only request an existing recipe in its own open window.
 * All sample stacks are produced from the server's recipe, never from client item data. */
public record RecipeChoice(int window,int token,Identifier recipeId) implements CustomPacketPayload {
    static final Type<RecipeChoice> ID=new Type<>(Identifier.parse("ic2:choose_recipe"));
    static final StreamCodec<RegistryFriendlyByteBuf,RecipeChoice> CODEC=StreamCodec.composite(
        ByteBufCodecs.VAR_INT,RecipeChoice::window,ByteBufCodecs.VAR_INT,RecipeChoice::token,
        Identifier.STREAM_CODEC,RecipeChoice::recipeId,RecipeChoice::new);
    @Override public Type<RecipeChoice> type(){return ID;}
    public record Result(int window,int token,boolean accepted) implements CustomPacketPayload {
        public static final Type<Result> ID=new Type<>(Identifier.parse("ic2:recipe_result"));
        static final StreamCodec<RegistryFriendlyByteBuf,Result> CODEC=StreamCodec.composite(
            ByteBufCodecs.VAR_INT,Result::window,ByteBufCodecs.VAR_INT,Result::token,
            ByteBufCodecs.BOOL,Result::accepted,Result::new);
        @Override public Type<Result> type(){return ID;}
    }
    public boolean apply(ServerPlayer user){
        if(!(user.containerMenu instanceof FactoryMenu menu)||menu.containerId!=window||user.isSpectator())return false;
        var level=user.level();
        if(RecipeExamples.example(recipeId)){
            if(level.recipeAccess().byKey(RecipeExamples.SPECIAL).isEmpty())return false;
            var selection=RecipeExamples.find(recipeId);
            return selection!=null&&menu.choose(level,user,selection);
        }
        return level.recipeAccess().byKey(ResourceKey.create(Registries.RECIPE,recipeId))
            .map(entry->menu.choose(level,user,entry)).orElse(false);
    }
    static void register(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent event)->event.registrar(IC2Profile.protocol())
            .playToClient(Result.ID,Result.CODEC)
            .playToServer(ID,CODEC,(data,ctx)->{
                if(ctx.player() instanceof ServerPlayer p){
                    boolean ok=data.apply(p);
                    PacketDistributor.sendToPlayer(p,new Result(data.window,data.token,ok));
                }
            }));
    }
}
