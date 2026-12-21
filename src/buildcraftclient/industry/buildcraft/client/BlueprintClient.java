package industry.buildcraft.client;


import industry.buildcraft.*;
import industry.ic2.*;
import java.util.*;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.common.NeoForge;
import static industry.buildcraft.BlueprintNet.*;

final class BlueprintClient {
    private static final Map<String,ModelPreview.Scene> scenes=new LinkedHashMap<>();
    private static final Parts incoming=new Parts(),preview=new Parts();
    private static Card.Header writing,viewing,selected;
    private static long next;
    private static int revision,menu,part;
    private static byte[] sending;
    static List<Card.Header> local=List.of();
    static Card.Header selected(){return selected;}
    static void refresh(){local=Plans.listLocal();revision++;}
    static int revision(){return revision;}
    static void register(IEventBus bus){
        bus.addListener((ModelEvent.BakingCompleted e)->scenes.clear());
        bus.addListener((RegisterPictureInPictureRenderersEvent e)->e.register(ModelPreview.View.class,ModelPreview::new));
        bus.addListener((RegisterClientPayloadHandlersEvent e)->e.register(Reply.ID,(msg,ctx)->receive(msg)));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e)->{
            scenes.clear();incoming.clear();preview.clear();writing=viewing=selected=null;sending=null;next=0;
        });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e)->send());
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Render.Post e)->{
            if(!(e.getScreen() instanceof AbstractContainerScreen<?> s))return;
            var slot=s.getRawHoveredSlot();if(slot==null||slot.index<0)return;
            var stack=slot.getItem();if(!(stack.getItem() instanceof Card))return;
            if(s.getMenu() instanceof FactoryMenu m&&m.key.equals("buildcraft:replacer")&&slot.index==0)return;
            var scene=view(stack,s.getMenu().containerId,slot.index);if(scene==null)return;
            var g=e.getGuiGraphics();
            int x=g.mouseX(),y=g.mouseY();
            int left=x+121<g.guiWidth()?x+13:Math.max(4,x-112);
            int top=y+168<g.guiHeight()?y+62:Math.max(4,y-114);
            g.nextStratum();g.fill(left-4,top-4,left+104,top+104,0xef100a16);
            g.outline(left-3,top-3,106,106,0x906336cc);
            scene.draw(g,left,top,100,100);
        });
    }
    static void openLibrary(){refresh();selected=null;sending=null;}
    static void select(int id,Card.Header header){
        sending=null;selected=header;ClientPacketDistributor.sendToServer(Input.choose(id,header));
    }
    static void rename(int id,String name){ClientPacketDistributor.sendToServer(Input.text(id,name));}
    static void delete(int id){
        if(selected!=null&&Plans.removeLocal(selected.key())){select(id,null);refresh();}
    }
    private static void store(String key,ModelPreview.Scene scene){
        if(scenes.size()>=12)scenes.remove(scenes.keySet().iterator().next());
        scenes.put(key,scene);
    }
    static ModelPreview.Scene view(ItemStack s,int menu,int slot){
        var mc=Minecraft.getInstance();if(mc.level==null)return null;
        if(Card.schematic(s)){
            var stamp=Card.stamp(s,mc.level.registryAccess());if(stamp.air())return null;
            var id="s"+stamp.hashCode();if(!scenes.containsKey(id))store(id,new ModelPreview.Scene(stamp));return scenes.get(id);
        }
        String id=Card.keyOf(s);if(!Plans.valid(id))return null;
        if(!scenes.containsKey(id)&&mc.level.getGameTime()>=next){
            next=mc.level.getGameTime()+8;
            ClientPacketDistributor.sendToServer(new Input(menu,PREVIEW,slot,id,"",new byte[0]));
        }
        return scenes.get(id);
    }
    private static void receive(Reply msg){
        var mc=Minecraft.getInstance();if(mc.player==null||mc.level==null||mc.player.containerMenu.containerId!=msg.menu())return;
        if(msg.part()<VIEW&&!(mc.player.containerMenu instanceof FactoryMenu m&&m.key.equals("buildcraft:library")))return;
        try{
            if(msg.part()==REQUEST){
                String id=msg.header().getStringOr("Key","");
                if(selected==null||!id.equals(selected.key()))return;
                sending=Plans.export(true,id);menu=msg.menu();part=0;return;
            }
            boolean forView=msg.part()>=VIEW;int index=msg.part()-(forView?VIEW:0);
            var fragments=forView?preview:incoming;
            if(index==0){
                fragments.clear();var h=Card.Header.read(msg.header());if(h==null)return;
                if(forView)viewing=h;else writing=h;
            }
            var h=forView?viewing:writing;if(h==null)return;
            var bytes=fragments.join(index,msg.length(),msg.block());
            if(bytes==null)return;
            if(forView){
                var payload=Plans.unpack(h.key(),bytes,mc.level.registryAccess());
                store(h.key(),new ModelPreview.Scene(payload));viewing=null;
            }else{
                Plans.storeLocal(h,bytes,mc.level.registryAccess());
                writing=null;refresh();mc.player.sendOverlayMessage(Component.translatable("buildcraft.blueprint.saved"));
            }
        }catch(IOException|RuntimeException ex){
            System.getLogger("buildcraft/snapshots").log(System.Logger.Level.WARNING,"Could not open snapshot",ex);
            if(msg.part()>=VIEW){viewing=null;preview.clear();next=mc.level.getGameTime()+100;}
            mc.player.sendOverlayMessage(Component.translatable("buildcraft.blueprint.failed"));
            if(msg.part()==REQUEST)select(msg.menu(),null);
        }
    }
    private static void send(){
        if(sending==null)return;
        var p=Minecraft.getInstance().player;
        if(selected==null||p==null||p.containerMenu.containerId!=menu){sending=null;return;}
        for(int i=0;i<16;i++){
            ClientPacketDistributor.sendToServer(new Input(menu,part,sending.length,selected.key(),"",BlueprintNet.part(sending,part)));
            if(++part*CHUNK>=sending.length){sending=null;return;}
        }
    }
}
