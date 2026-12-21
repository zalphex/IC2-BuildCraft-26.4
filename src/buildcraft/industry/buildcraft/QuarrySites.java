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

import it.unimi.dsi.fastutil.longs.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.world.chunk.*;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** Additional chunks occupied by a working frame, independent of the shared IC2 activity square. */
final class QuarrySites {
    private static final TicketController TICKETS=new TicketController(key("quarry"),QuarrySites::restore);
    private static final Map<ServerLevel,Map<BlockPos,Lease>> levels=new WeakHashMap<>();
    private static final class Lease {
        final BlockPos key;
        final LongOpenHashSet held=new LongOpenHashSet();
        Area frame;
        long expires;
        boolean restored;
        Lease(BlockPos p){key=p.immutable();}
        void close(ServerLevel w){
            for(long code:held)force(w,key,code,false);
            held.clear();
        }
    }
    private static void force(ServerLevel w,BlockPos pos,long code,boolean add){
        TICKETS.forceChunk(w,pos,ChunkPos.getX(code),ChunkPos.getZ(code),add,false);
    }
    static void register(IEventBus bus){
        bus.addListener((RegisterTicketControllersEvent e)->e.register(TICKETS));
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e)->{if(e.getLevel() instanceof ServerLevel w){levels.remove(w);Construction.unload(w);}if(e.getLevel() instanceof Level level)Gantry.unload(level);});
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post e)->{
            if(!(e.getLevel() instanceof ServerLevel w))return;
            var leases=levels.get(w);if(leases==null)return;
            leases.values().removeIf(t->{
                if(t.restored&&w.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(t.key))){
                    t.restored=false;t.expires=w.getGameTime()+80;
                    if(!(w.getBlockEntity(t.key) instanceof Quarry))t.expires=0;
                }
                if(w.getGameTime()<t.expires)return false;
                t.close(w);return true;
            });
            if(leases.isEmpty())levels.remove(w);
        });
    }
    private static void restore(ServerLevel w,TicketHelper helper){
        for(var id:helper.getEntityTickets().keySet())helper.removeAllTickets(id);
        for(var e:helper.getBlockTickets().entrySet()){
            var pos=e.getKey();long home=ChunkPos.pack(pos);
            if(!e.getValue().normal().contains(home)||Settings.loading.get()==Settings.Load.NONE){helper.removeAllTickets(pos);continue;}
            long x=ChunkPos.getX(home),z=ChunkPos.getZ(home);
            var lease=new Lease(pos);lease.restored=true;lease.expires=w.getGameTime()+2400;
            for(long code:e.getValue().naturalSpawning())helper.removeTicket(pos,code,true);
            for(long code:e.getValue().normal()){
                if(Math.abs(x-ChunkPos.getX(code))<=17&&Math.abs(z-ChunkPos.getZ(code))<=17&&ChunkPos.unpack(code).isValid())lease.held.add(code);
                else helper.removeTicket(pos,code,false);
            }
            levels.computeIfAbsent(w,k->new HashMap<>()).put(pos,lease);
        }
    }
    static void close(ServerLevel w,BlockPos p){
        var leases=levels.get(w);if(leases==null)return;
        var lease=leases.remove(p);if(lease!=null)lease.close(w);
    }
    static int held(ServerLevel w,BlockPos p){
        var leases=levels.get(w);var lease=leases==null?null:leases.get(p);return lease==null?0:lease.held.size();
    }
    static boolean ready(ServerLevel w,BlockPos p,Area frame,boolean request){
        boolean force=request&&Settings.loading.get()!=Settings.Load.NONE;
        var leases=levels.get(w);
        Lease lease=leases==null?null:leases.get(p);
        if(force){
            if(lease==null)lease=levels.computeIfAbsent(w,k->new HashMap<>()).computeIfAbsent(p,Lease::new);
            lease.restored=false;lease.expires=w.getGameTime()+40;
            if(lease.frame!=frame){
                lease.frame=frame;
                long home=ChunkPos.pack(p);
                for(var it=lease.held.iterator();it.hasNext();){
                    long k=it.nextLong();int x=ChunkPos.getX(k),z=ChunkPos.getZ(k);
                    if(k!=home&&(x<frame.min().getX()>>4||x>frame.max().getX()>>4||z<frame.min().getZ()>>4||z>frame.max().getZ()>>4)){
                        force(w,p,k,false);it.remove();
                    }
                }
                if(lease.held.add(home))force(w,p,home,true);
            }
        }
        boolean ready=true;
        for(int x=frame.min().getX()>>4;x<=frame.max().getX()>>4;x++)for(int z=frame.min().getZ()>>4;z<=frame.max().getZ()>>4;z++){
            long code=ChunkPos.pack(x,z);
            if(force&&!lease.held.contains(code)){
                if(!ActiveChunks.prepare(w,code)){ready=false;continue;}
                lease.held.add(code);force(w,p,code,true);
            }else if(w.getChunkSource().getChunkNow(x,z)==null)ready=false;
        }
        return ready;
    }
}
