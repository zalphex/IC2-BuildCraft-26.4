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


import java.io.IOException;
import net.minecraft.server.level.ServerPlayer;
import static industry.ic2.Readings.*;
import static industry.buildcraft.BlueprintNet.*;

/** Two independent 50-tick channels. Uploads are valid only while the same player is using this library. */
public final class Library extends Station {
    private UUID selectedBy;
    private String selected="",label="",source="";
    private int upload,download,timeout,error,part;
    private byte[] outgoing;
    private final Parts incoming=new Parts();
    Library(BlockPos p,BlockState s){super(p,s,4);}
    @Override public int slotLimit(int slot){return 1;}
    @Override public boolean canPlaceItem(int slot,ItemStack s){return slot==0?Card.header(s)!=null:slot==2&&Card.snapshot(s);}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack item,Direction face){return slot==1||slot==3;}
    @Override public Boolean hasWork(){return upload>0||download>0;}
    private void reset(boolean selection){
        upload=timeout=0;incoming.clear();
        if(selection){selectedBy=null;selected=label="";}
        changed();
    }
    private boolean viewing(ServerPlayer p){
        return p!=null&&p.level()==level&&p.containerMenu instanceof FactoryMenu menu&&menu.pos.equals(worldPosition)&&menu.stillValid(p);
    }
    private boolean writable(){return Card.snapshot(getItem(2))&&getItem(3).isEmpty();}
    void receive(ServerPlayer p,Input msg){
        if(!viewing(p)||p.containerMenu.containerId!=msg.menu())return;
        if(msg.part()==CANCEL){
            if(p.getUUID().equals(selectedBy))reset(true);
            return;
        }
        if(msg.part()==SELECT&&Plans.valid(msg.hash())){
            if(selectedBy!=null&&!selectedBy.equals(p.getUUID())&&upload>0)return;
            reset(true);error=0;selectedBy=p.getUUID();selected=msg.hash();label=Card.clean(msg.label(),64);
            return;
        }
        if(msg.part()<0||upload<50||!writable()||!p.getUUID().equals(selectedBy)||!msg.hash().equals(selected)||timeout<=0)return;
        try{
            byte[] data=incoming.join(msg.part(),msg.length(),msg.block());
            timeout=200;active((ServerLevel)level);
            if(data==null)return;
            var plan=Plans.unpack(selected,data,level.registryAccess());
            // Recompute the price, normalize world-dependent data and issue a new server-side header.
            String key=Plans.save(plan,level.registryAccess());if(!Plans.valid(key))throw new IOException("Write failed");
            var out=new Card.Header(key,plan.template,p.getUUID(),p.getName().getString(),System.currentTimeMillis(),label);
            removeItem(2,1);setItem(3,out.stack());
            reset(false);error=0;
        }catch(IOException|RuntimeException invalid){error=2;reset(true);}
    }
    private boolean readCard(ServerLevel w){
        if(getItem(0).isEmpty()||!getItem(1).isEmpty()){
            download=part=0;outgoing=null;source="";return false;
        }
        var header=Card.header(getItem(0));
        if(header==null)return false;
        if(!source.equals(header.key())){
            download=part=0;outgoing=null;source=header.key();error=0;
        }
        if(download<50){download++;return true;}
        if(outgoing==null)try{outgoing=Plans.export(false,source);}
        catch(IOException|RuntimeException missing){error=1;}
        if(outgoing!=null){
            int end=Math.min((outgoing.length+CHUNK-1)/CHUNK,part+16);
            for(var p:w.players())if(viewing(p))for(int i=part;i<end;i++)BlueprintNet.send(p,header,outgoing,i);
            part=end;
            if(part*CHUNK<outgoing.length)return true;
        }
        setItem(1,removeItem(0,1));download=part=0;outgoing=null;source="";return true;
    }
    private boolean writeCard(ServerLevel w){
        if(selectedBy==null)return false;
        var p=w.getServer().getPlayerList().getPlayer(selectedBy);
        if(!viewing(p)){reset(true);return false;}
        if(!writable()){if(upload!=0)reset(false);return false;}
        if(upload<50){upload++;return true;}
        if(timeout==0){BlueprintNet.request(p,selected);timeout=200;return true;}
        if(--timeout<=0){reset(true);error=2;}
        return false;
    }
    @Override protected boolean work(ServerLevel w){
        boolean working=readCard(w)|writeCard(w);
        if(working)active(w);
        return working;
    }
    @Override public void readings(Readings d){
        super.readings(d);d.put(A,download);d.put(B,upload);d.put(C,error);d.put(D,!selected.isEmpty());d.put(E,incoming.size());
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        source=in.getStringOr("Reading","");download=Math.clamp(in.getIntOr("Download",0),0,50);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);out.putString("Reading",source);out.putInt("Download",download);
    }
}
