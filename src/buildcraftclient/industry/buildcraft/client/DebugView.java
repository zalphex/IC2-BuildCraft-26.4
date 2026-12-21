package industry.buildcraft.client;


import industry.buildcraft.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.components.debug.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.AppendDebugScreenProfilesEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class DebugView implements DebugScreenEntry {
    public static final ResourceKey<DebugScreenEntry> KEY=ResourceKey.create(ClientRegistries.DEBUG_SCREEN_ENTRY,BuildCraft.key("machine"));
    private static java.lang.ref.WeakReference<Level> levelSeen=new java.lang.ref.WeakReference<>(null);
    private static Debugger.Report latest;
    private static BlockPos pinned;
    private static Direction side;
    private static long next,arrived;
    static void register(IEventBus bus){
        var entries=DeferredRegister.create(ClientRegistries.DEBUG_SCREEN_ENTRY,"buildcraft");
        entries.register("machine",DebugView::new);entries.register(bus);
        bus.addListener((AppendDebugScreenProfilesEvent e)->e.includeInProfile(KEY,DebugScreenProfile.DEFAULT,DebugScreenEntryStatus.IN_OVERLAY));
        bus.addListener((RegisterClientPayloadHandlersEvent e)->e.register(Debugger.Report.ID,(msg,ctx)->{
            var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;
            levelSeen=new java.lang.ref.WeakReference<>(mc.level);latest=msg;arrived=mc.level.getGameTime();
            if(msg.pin()==1){pinned=msg.position();side=msg.side();}
            if(msg.pin()==-1){pinned=null;latest=null;}
            if(msg.pin()!=0)mc.player.sendOverlayMessage(Component.literal("BuildCraft  "+(pinned==null?"—":"F3 · "+pinned.toShortString())));
        }));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            (net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut e)->{latest=null;pinned=null;levelSeen.clear();next=0;});
    }
    static Station pinnedStation(){
        if(pinned==null)return null;
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.level!=levelSeen.get()){pinned=null;latest=null;next=0;return null;}
        if(mc.player==null||!Debugger.allowed(mc.player))return null;
        if(mc.level.isLoaded(pinned)&&mc.level.getBlockEntity(pinned) instanceof Station s)return s;
        if(mc.level.getGameTime()>arrived+10){pinned=null;latest=null;}
        return null;
    }
    @Override public boolean isAllowed(boolean reduced){return !reduced;}
    @Override public void display(DebugScreenDisplayer out,Level debugWorld,LevelChunk client,LevelChunk server){
        var mc=Minecraft.getInstance();
        // DebugScreenOverlay may supply the integrated server level. Rendering only reads the client view.
        Level world=mc.level;
        if(world==null||mc.player==null||!Debugger.allowed(mc.player))return;
        if(world!=levelSeen.get()){levelSeen=new java.lang.ref.WeakReference<>(world);pinned=null;latest=null;next=0;}
        BlockPos target=pinned;Direction face=side;
        // The local geometry remains pinned until the block disappears or the player releases it.
        // A fresh numeric report still requires interaction range on both the client and the server.
        if(target!=null&&(pinnedStation()==null||!mc.player.isWithinBlockInteractionRange(target,2)))target=null;
        if(target==null){
            if(!(mc.hitResult instanceof BlockHitResult h)||!(world.getBlockEntity(h.getBlockPos()) instanceof Station))return;
            target=h.getBlockPos();face=h.getDirection();
        }
        long now=world.getGameTime();
        if(now>=next||now+5<next){
            next=now+4;
            ClientPacketDistributor.sendToServer(new Debugger.Inspect(target,face));
        }
        if(latest!=null&&now<=arrived+20&&latest.position().equals(target)&&latest.side()==face)out.addToGroup(DebugGroups.LOOKING_AT_BLOCK,latest.lines());
    }
}
