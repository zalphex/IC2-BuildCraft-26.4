package industry.ic2.client;


import industry.ic2.Controls;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.*;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.settings.KeyConflictContext;


final class KeyControls {
    private static final KeyMapping.Category CATEGORY=new KeyMapping.Category(Identifier.parse("ic2:controls"));
    private static final KeyMapping[] KEYS={
        map("alt",InputConstants.KEY_LALT),map("boost",InputConstants.KEY_LCONTROL),map("mode",InputConstants.KEY_M),
        map("side",InputConstants.KEY_C),map("info",InputConstants.KEY_X)};
    private static int previous=-1;
    private static int previousPlayer;
    private static KeyMapping map(String key,int code){
        return new KeyMapping("key.ic2."+key,KeyConflictContext.IN_GAME,InputConstants.Type.KEYBOARD,code,CATEGORY);
    }
    static void register(IEventBus bus){
        bus.addListener((RegisterKeyMappingsEvent event)->{
            event.registerCategory(CATEGORY);
            for(var key:KEYS)event.register(key);
        });
        NeoForge.EVENT_BUS.addListener(KeyControls::before);
    }
    private static void before(ClientTickEvent.Pre e){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null||mc.getConnection()==null){previous=-1;Controls.local(0);return;}
        int flags=0;
        if(mc.gui.screen()==null&&mc.isWindowActive()){
            for(int i=0;i<KEYS.length;i++)if(KEYS[i].isDown())flags|=1<<i;
            if(mc.options.keyJump.isDown())flags|=Controls.JUMP;
            if(mc.options.keyUp.isDown())flags|=Controls.FORWARD;
        }
        Controls.local(flags);
        int session=System.identityHashCode(mc.player);
        if(flags!=previous||previousPlayer!=session){
            ClientPacketDistributor.sendToServer(new Controls(flags));
            previous=flags;previousPlayer=session;
        }
    }
}
