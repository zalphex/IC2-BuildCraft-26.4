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


import java.util.concurrent.CompletableFuture;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.*;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Perspective map of the 17 x 17 chunk window. One height and one map-colour index per column.
 * Work is budgeted; terrain outside the view arrives asynchronously on the server chunk scheduler. */
public final class ZoneMap {
    public static final int R=8;
    public record Input(int menu,int op,int x,int z,int endX,int endZ) implements CustomPacketPayload {
        public static final Type<Input> ID=new Type<>(key("map_action"));
        static final StreamCodec<RegistryFriendlyByteBuf,Input> CODEC=StreamCodec.composite(
            ByteBufCodecs.VAR_INT,Input::menu,ByteBufCodecs.VAR_INT,Input::op,ByteBufCodecs.INT,Input::x,ByteBufCodecs.INT,Input::z,
            ByteBufCodecs.INT,Input::endX,ByteBufCodecs.INT,Input::endZ,Input::new);
        public Type<Input> type(){return ID;}
    }
    public record Overlay(int menu,int layer,long[] changes) implements CustomPacketPayload {
        public static final Type<Overlay> ID=new Type<>(key("map_overlay"));
        static final StreamCodec<RegistryFriendlyByteBuf,Overlay> CODEC=StreamCodec.composite(
            ByteBufCodecs.VAR_INT,Overlay::menu,ByteBufCodecs.VAR_INT,Overlay::layer,ByteBufCodecs.LONG_ARRAY,Overlay::changes,Overlay::new);
        public Type<Overlay> type(){return ID;}
    }
    public record Tile(int menu,int x,int z,byte[] pixels) implements CustomPacketPayload {
        public static final Type<Tile> ID=new Type<>(key("map_tile"));
        static final StreamCodec<RegistryFriendlyByteBuf,Tile> CODEC=StreamCodec.composite(
            ByteBufCodecs.VAR_INT,Tile::menu,ByteBufCodecs.INT,Tile::x,ByteBufCodecs.INT,Tile::z,
            ByteBufCodecs.fixedSizeByteArray(768),Tile::pixels,Tile::new);
        public Type<Tile> type(){return ID;}
        public int y(int i){return (short)((pixels[3*i]<<8)|(pixels[3*i+1]&255));}
        public int color(int i){return pixels[3*i+2]&255;}
    }
    public static int ceiling(Level level,BlockPos origin){
        var pos=origin.mutable();int top=level.getMaxY();
        while(pos.getY()<top&&!level.getBlockState(pos).isFaceSturdy(level,pos,Direction.DOWN))pos.move(Direction.UP);
        return Math.max(level.getMinY(),Math.floorDiv(pos.getY(),32)*32);
    }
    public static int sample(ChunkAccess c,int x,int z,int height){
        var p=new BlockPos.MutableBlockPos();
        int max=Math.min(height,c.getHeight(Heightmap.Types.WORLD_SURFACE,x,z));
        for(int y=max;y>=c.getMinY();y--){
            p.set(x,y,z);var s=c.getBlockState(p);if(s.isAir())continue;
            MapColor color=s.getMapColor(c,p);
            if(color!=MapColor.NONE&&color.col!=0)return (y<<8)|color.id;
        }
        return Short.MIN_VALUE<<8;
    }
    public static Tile tile(ChunkAccess c,int height,int menu){
        byte[] bytes=new byte[768];var pos=c.getPos();
        for(int i=0;i<256;i++){
            int n=sample(c,pos.getMinBlockX()+(i&15),pos.getMinBlockZ()+(i>>4),height);
            bytes[3*i]=(byte)(n>>16);bytes[3*i+1]=(byte)(n>>8);bytes[3*i+2]=(byte)n;
        }
        return new Tile(menu,pos.x(),pos.z(),bytes);
    }
    private static final Map<ServerPlayer,ZoneMap> viewers=new WeakHashMap<>();
    private final Set<Long> sent=new HashSet<>();
    private final Deque<Long> waiting=new ArrayDeque<>();
    private int cx,cz,height=Integer.MIN_VALUE;
    private final int menu;
    private final Zone[] shadows=new Zone[16];
    private final int[] seen=new int[16];
    private boolean moved=true;
    private void update(ServerPlayer player,ZonePlanner zone){
        int left=((cx-R)*16-station.getX())>>4,right=((cx+R)*16+15-station.getX())>>4;
        int top=((cz-R)*16-station.getZ())>>4,bottom=((cz+R)*16+15-station.getZ())>>4;
        for(int i=0;i<16;i++){
            int version=zone.modified(i);
            if(!moved&&version==seen[i])continue;
            seen[i]=version;
            var layer=zone.layer(i);
            if(shadows[i]==null){
                if(layer.empty())continue;
                shadows[i]=new Zone();
            }
            var delta=layer.changes(shadows[i],left,top,right,bottom);
            if(delta.length==0)continue;
            shadows[i].patch(delta);
            PacketDistributor.sendToPlayer(player,new Overlay(menu,i,delta));
        }
        moved=false;
    }
    private final BlockPos station;
    private CompletableFuture<ChunkResult<ChunkAccess>> pending;
    private long outstanding,availableAt;
    private ZoneMap(FactoryMenu m){menu=m.containerId;station=m.pos;cx=m.pos.getX()>>4;cz=m.pos.getZ()>>4;}
    private boolean nearby(long k){return Math.abs(ChunkPos.getX(k)-cx)<=R&&Math.abs(ChunkPos.getZ(k)-cz)<=R;}
    private void move(ServerPlayer p,int x,int z){
        int nextX=x>>4,nextZ=z>>4;
        if(Math.abs(nextX-cx)>16||Math.abs(nextZ-cz)>16||!p.level().getWorldBorder().isWithinBounds(new BlockPos(x,station.getY(),z)))return;
        moved|=cx!=nextX||cz!=nextZ;
        cx=nextX;cz=nextZ;
        int cap=ceiling(p.level(),p.blockPosition());
        if(height!=cap){height=cap;sent.clear();}
        sent.removeIf(k->!nearby(k));waiting.clear();
        // Queue concentric squares. At most one asynchronous full chunk is pending for this user.
        for(int r=0;r<=R;r++)for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++){
            if(Math.max(Math.abs(dx),Math.abs(dz))!=r)continue;
            long code=ChunkPos.pack(cx+dx,cz+dz);
            if(!sent.contains(code)&&(pending==null||outstanding!=code))waiting.addLast(code);
        }
    }
    private void push(ServerPlayer p,ChunkAccess c){
        long key=c.getPos().pack();
        if(nearby(key)&&sent.add(key))PacketDistributor.sendToPlayer(p,tile(c,height,menu));
    }
    private boolean tick(ServerPlayer p){
        if(p.hasDisconnected()||!(p.containerMenu instanceof FactoryMenu current)||current.containerId!=menu
                ||!current.pos.equals(station)||!current.stillValid(p))return true;
        if(!(p.level().getBlockEntity(station) instanceof ZonePlanner planner))return true;
        update(p,planner);
        var source=p.level().getChunkSource();
        if(pending!=null&&pending.isDone()){
            var chunk=pending.isCompletedExceptionally()?null:pending.getNow(null).orElse(null);
            if(chunk!=null)push(p,chunk);pending=null;
        }
        int checked=waiting.size(),left=12;
        while(checked-->0&&left>0){
            long k=waiting.removeFirst();int x=ChunkPos.getX(k),z=ChunkPos.getZ(k);
            var chunk=source.getChunkNow(x,z);
            if(chunk!=null){push(p,chunk);left--;continue;}
            if(pending!=null){waiting.addLast(k);continue;}
            outstanding=k;pending=source.getChunkFuture(x,z,ChunkStatus.FULL,true);
        }
        return false;
    }
    private static void input(Input request,ServerPlayer p){
        if(!(p.containerMenu instanceof FactoryMenu menu)||menu.containerId!=request.menu||!menu.stillValid(p)||
             !(p.level().getBlockEntity(menu.pos) instanceof ZonePlanner planner))return;
        var map=viewers.compute(p,(k,old)->old!=null&&old.menu==menu.containerId&&old.station.equals(menu.pos)?old:new ZoneMap(menu));
        if(request.op==0){map.move(p,request.x,request.z);return;}
        int color=Brush.shade(menu.getCarried());
        if(color<0||p.isSpectator()||Math.abs((long)request.op)!=1||p.level().getGameTime()<map.availableAt)return;
        if(!map.nearby(ChunkPos.pack(request.x>>4,request.z>>4))||!map.nearby(ChunkPos.pack(request.endX>>4,request.endZ>>4)))return;
        int x=menu.pos.getX(),z=menu.pos.getZ();
        planner.paint(color,request.x-x,request.z-z,request.endX-x,request.endZ-z,request.op==1);
        map.availableAt=p.level().getGameTime()+1;
    }
    static void register(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent e)->{
            var r=e.registrar("1");r.playToClient(Tile.ID,Tile.CODEC);r.playToClient(Overlay.ID,Overlay.CODEC);
            r.playToServer(Input.ID,Input.CODEC,(m,c)->{if(c.player() instanceof ServerPlayer p)input(m,p);});
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e)->viewers.entrySet().removeIf(x->x.getValue().tick(x.getKey())));
    }
}
