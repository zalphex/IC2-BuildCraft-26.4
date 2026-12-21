package industry.ic2;


import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** The packet represents input only. Checks, effects and inventories remain on the server. */
public record Controls(int buttons) implements CustomPacketPayload {
    public static final int ALT=1,BOOST=2,MODE=4,SIDE=8,INFO=16,JUMP=32,FORWARD=64;
    static final Type<Controls> ID=new Type<>(Identifier.parse("ic2:keys"));
    static final StreamCodec<RegistryFriendlyByteBuf,Controls> CODEC=StreamCodec.composite(ByteBufCodecs.VAR_INT,Controls::buttons,Controls::new);
    private static final Map<ServerPlayer,Integer> keys=new WeakHashMap<>();
    private static volatile int local;
    static void register(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar(IC2Profile.protocol()).playToServer(ID,CODEC,(data,ctx)->{
            if(ctx.player() instanceof ServerPlayer p){
                if(data.buttons==0)keys.remove(p);else keys.put(p,data.buttons&127);
            }
        }));
    }
    public static void local(int flags){local=flags;}
    public static boolean held(Player p,int key){
        return p!=null&&((p instanceof ServerPlayer sp?keys.getOrDefault(sp,0):p.level().isClientSide()?local:0)&key)!=0;
    }
    public static boolean mode(Player p){return held(p,MODE);}
    public static boolean alt(Player p){return held(p,ALT);}
    @Override public Type<Controls> type(){return ID;}
}
