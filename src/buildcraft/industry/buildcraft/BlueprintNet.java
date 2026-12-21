package industry.buildcraft;

import industry.ic2.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import static industry.buildcraft.BuildCraft.*;


import java.io.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Transfer actions are tied to the open server-side menu. No packet can choose a remote machine or a file name. */
public final class BlueprintNet {
    private BlueprintNet(){}
    public static final int CHUNK=4096,RENAME=-1,SELECT=-2,CANCEL=-3,REQUEST=-4,PREVIEW=-5,VIEW=65536;
    private static final byte[] EMPTY={};
    public record Input(int menu,int part,int length,String hash,String label,byte[] block) implements CustomPacketPayload {
        public static final Type<Input> ID=new Type<>(key("plan_input"));
        static final StreamCodec<RegistryFriendlyByteBuf,Input> CODEC=StreamCodec.composite(
            ByteBufCodecs.VAR_INT,Input::menu,ByteBufCodecs.VAR_INT,Input::part,ByteBufCodecs.VAR_INT,Input::length,
            ByteBufCodecs.stringUtf8(64),Input::hash,ByteBufCodecs.stringUtf8(128),Input::label,ByteBufCodecs.byteArray(CHUNK),Input::block,Input::new);
        public Type<Input> type(){return ID;}
        public static Input text(int menu,String value){return new Input(menu,RENAME,0,"",value,EMPTY);}
        public static Input choose(int menu,Card.Header h){return new Input(menu,h==null?CANCEL:SELECT,0,h==null?"":h.key(),h==null?"":h.name(),EMPTY);}
    }
    public record Reply(int menu,int part,int length,CompoundTag header,byte[] block) implements CustomPacketPayload {
        public static final Type<Reply> ID=new Type<>(key("plan_reply"));
        static final StreamCodec<RegistryFriendlyByteBuf,Reply> CODEC=StreamCodec.composite(
            ByteBufCodecs.VAR_INT,Reply::menu,ByteBufCodecs.VAR_INT,Reply::part,ByteBufCodecs.VAR_INT,Reply::length,
            ByteBufCodecs.COMPOUND_TAG,Reply::header,ByteBufCodecs.byteArray(CHUNK),Reply::block,Reply::new);
        public Type<Reply> type(){return ID;}
    }
    public static final class Parts {
        private ByteArrayOutputStream data;
        private int next,length;
        public void clear(){data=null;length=next=0;}
        public int size(){return data==null?0:data.size();}
        public byte[] join(int part,int total,byte[] block)throws IOException{
            if(part!=next||part<0||total<1||total>Plans.TRANSFER_LIMIT||next>0&&total!=length||
                block.length!=Math.min(CHUNK,total-part*CHUNK)||block.length==0){
                clear();throw new IOException("Unexpected snapshot fragment");
            }
            if(next==0){length=total;data=new ByteArrayOutputStream(Math.min(total,CHUNK));}
            data.writeBytes(block);next++;
            if(data.size()<length)return null;
            byte[] result=data.toByteArray();clear();return result;
        }
    }
    public static byte[] part(byte[] data,int n){return Arrays.copyOfRange(data,n*CHUNK,Math.min(data.length,(n+1)*CHUNK));}
    static void request(ServerPlayer p,String hash){
        if(p.connection==null||!p.connection.hasChannel(Reply.ID))return;
        var v=new CompoundTag();v.putString("Key",hash);
        PacketDistributor.sendToPlayer(p,new Reply(p.containerMenu.containerId,REQUEST,0,v,EMPTY));
    }
    static void send(ServerPlayer p,Card.Header h,byte[] bytes,int index){
        if(p.connection==null||!p.connection.hasChannel(Reply.ID))return;
        PacketDistributor.sendToPlayer(p,new Reply(p.containerMenu.containerId,index,bytes.length,index==0?h.tag():new CompoundTag(),part(bytes,index)));
    }
    private static final Map<ServerPlayer,Feed> views=new WeakHashMap<>();
    private static final class Feed {
        int menu,index,slot;
        long expires;
        Card.Header header;
        byte[] bytes;
        Feed(ServerPlayer p,Input input){
            menu=input.menu();slot=input.length();
            header=Card.header(p.containerMenu.getSlot(slot).getItem());
            if(header==null||!header.key().equals(input.hash()))return;
            expires=p.level().getGameTime()+5;
            try{bytes=Plans.export(false,header.key());}catch(IOException ignored){}
        }
        boolean send(ServerPlayer p){
            if(p.hasDisconnected()||p.containerMenu.containerId!=menu||slot<0||slot>=p.containerMenu.slots.size())return true;
            if(bytes!=null){
                if(!header.key().equals(Card.keyOf(p.containerMenu.getSlot(slot).getItem())))return true;
                for(int n=0;n<16;n++){
                    var packet=new Reply(menu,index+VIEW,bytes.length,index==0?header.tag():new CompoundTag(),part(bytes,index));
                    PacketDistributor.sendToPlayer(p,packet);
                    if(++index*CHUNK>=bytes.length){bytes=null;break;}
                }
            }
            return bytes==null&&p.level().getGameTime()>=expires;
        }
    }
    static void register(IEventBus bus){
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e)->
            views.entrySet().removeIf(x->x.getValue().send(x.getKey())));
        bus.addListener((RegisterPayloadHandlersEvent e)->{
            var r=e.registrar("1");r.playToClient(Reply.ID,Reply.CODEC);
            r.playToServer(Input.ID,Input.CODEC,(msg,c)->{
                if(msg.part()==PREVIEW&&c.player() instanceof ServerPlayer p&&p.containerMenu.containerId==msg.menu()
                    &&msg.length()>=0&&msg.length()<p.containerMenu.slots.size()&&p.containerMenu.stillValid(p)&&!views.containsKey(p)){
                    views.put(p,new Feed(p,msg));return;
                }
                if(c.player() instanceof ServerPlayer p&&p.containerMenu instanceof FactoryMenu menu&&menu.containerId==msg.menu()&&menu.stillValid(p)){
                    var tile=p.level().getBlockEntity(menu.pos);
                    if(tile instanceof Architect a&&msg.part()==RENAME)a.title(msg.label());
                    if(tile instanceof Library lib)lib.receive(p,msg);
                }
            });
        });
    }
}
