package industry.ic2;


import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.level.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Short, shared and non-persistent tickets for the moving work front outside a machine's square.
 * Vanilla tickets are asynchronous. A request never invokes Level.getChunk or waits on generation.
 * The persistent owner is always the machine's own square, managed by ActiveChunks.
 */
final class WorkArea {
    private static final DeferredRegister<TicketType> TYPES=DeferredRegister.create(Registries.TICKET_TYPE,"ic2");
    private static final java.util.function.Supplier<TicketType> FRONT=TYPES.register("work_area",()->
        new TicketType(TicketType.NO_TIMEOUT,TicketType.FLAG_LOADING|TicketType.FLAG_SIMULATION,false));
    /** Load only. The actual owner is the only one allowed to start persistent simulation. */
    private static final java.util.function.Supplier<TicketType> PREPARE=TYPES.register("preparing_chunk",()->
        new TicketType(TicketType.NO_TIMEOUT,TicketType.FLAG_LOADING,false));
    private static final int RADIUS=ChunkLevel.byStatus(FullChunkStatus.FULL)-ChunkLevel.byStatus(FullChunkStatus.ENTITY_TICKING);
    private static final int LIMIT=48;
    private static final Map<ServerLevel,Pool> POOLS=new WeakHashMap<>();
    private static final class Pool {
        final Long2IntOpenHashMap owners=new Long2IntOpenHashMap();
        final Set<WorkArea> areas=new HashSet<>();
        final Long2LongOpenHashMap preparing=new Long2LongOpenHashMap();
        long tick;
        int starts;
        void acquire(ServerLevel w,long chunk){
            if(owners.addTo(chunk,1)==0)w.getChunkSource().addTicketWithRadius(FRONT.get(),ChunkPos.unpack(chunk),RADIUS);
        }
        void release(ServerLevel w,long chunk){
            if(owners.addTo(chunk,-1)==1){
                owners.remove(chunk);
                w.getChunkSource().removeTicketWithRadius(FRONT.get(),ChunkPos.unpack(chunk),RADIUS);
            }
        }
        void advance(ServerLevel w){
            tick++;starts=0;
            for(var it=preparing.long2LongEntrySet().fastIterator();it.hasNext();){
                var entry=it.next();
                // If processing stops midway, nothing will renew the transient request.
                if(entry.getLongValue()<=tick){
                    w.getChunkSource().removeTicketWithRadius(PREPARE.get(),ChunkPos.unpack(entry.getLongKey()),0);
                    it.remove();
                }
            }
            boolean disabled=!ActiveChunks.enabled();
            for(var it=areas.iterator();it.hasNext();){
                var a=it.next();
                for(var entries=a.held.long2LongEntrySet().fastIterator();entries.hasNext();){
                    var e=entries.next();
                    if(disabled||e.getLongValue()<=tick){
                        release(w,e.getLongKey());entries.remove();
                    }
                }
                if(a.held.isEmpty())it.remove();
            }
        }
    }
    private final Long2LongOpenHashMap held=new Long2LongOpenHashMap();
    static void register(IEventBus bus){
        TYPES.register(bus);
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e)->{if(e.getLevel() instanceof ServerLevel w)POOLS.remove(w);});
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOW,(LevelTickEvent.Post e)->{
            if(e.getLevel() instanceof ServerLevel w){
                var p=POOLS.get(w);if(p==null)return;
                p.advance(w);if(p.areas.isEmpty()&&p.preparing.isEmpty())POOLS.remove(w);
            }
        });
    }
    static boolean prepare(ServerLevel w,long key){
        var chunks=w.getChunkSource();
        if(chunks.getChunkNow(ChunkPos.getX(key),ChunkPos.getZ(key))!=null)return true;
        var pool=POOLS.computeIfAbsent(w,k->new Pool());
        if(pool.owners.containsKey(key))return false;
        if(!pool.preparing.containsKey(key)){
            int budget=ActiveChunks.budget();
            if(pool.starts>=budget||pool.preparing.size()>=Math.max(16,8*budget))return false;
            var target=ChunkPos.unpack(key);
            if(!target.isValid()||!w.getWorldBorder().isWithinBounds(target))return false;
            pool.starts++;
            chunks.addTicketWithRadius(PREPARE.get(),target,0);
        }
        pool.preparing.put(key,pool.tick+2);
        return false;
    }
    static int pending(ServerLevel w){
        var pool=POOLS.get(w);return pool==null?0:pool.preparing.size();
    }
    boolean contains(long k){return held.containsKey(k);}
    int size(){return held.size();}
    /** The caller only uses the requested position after both block and entity data are ready. */
    boolean reach(ServerLevel w,long key){
        var pool=POOLS.computeIfAbsent(w,k->new Pool());
        if(!held.containsKey(key)){
            var chunk=ChunkPos.unpack(key);
            if(!chunk.isValid()||!w.getWorldBorder().isWithinBounds(chunk))return false;
            if(!pool.owners.containsKey(key)&&!pool.preparing.containsKey(key)&&w.getChunkSource().getChunkNow(chunk.x(),chunk.z())==null){
                if(pool.starts>=ActiveChunks.budget())return false;
                pool.starts++;
            }
            if(held.size()>=LIMIT){
                // First evict the oldest idle chunk. Never steal the front of a job still being processed.
                long oldest=pool.tick+38,drop=Long.MIN_VALUE;
                for(var i=held.long2LongEntrySet().fastIterator();i.hasNext();){
                    var e=i.next();
                    if(e.getLongValue()<oldest){oldest=e.getLongValue();drop=e.getLongKey();}
                }
                if(drop==Long.MIN_VALUE)return false;
                held.remove(drop);pool.release(w,drop);
            }
            pool.acquire(w,key);pool.areas.add(this);
        }
        held.put(key,pool.tick+40);
        return w.isPositionTickingWithEntitiesLoaded(key);
    }
    void close(ServerLevel w){
        var pool=POOLS.get(w);
        if(pool!=null&&pool.areas.remove(this))for(long key:held.keySet())pool.release(w,key);
        held.clear();
    }
}
