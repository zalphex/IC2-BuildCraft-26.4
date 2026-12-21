package industry.ic2;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.world.chunk.*;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * NeoForge 26.4.0.34-beta, common/world/chunk/TicketController.java and ForcedChunkManager.java.
 * Each active source chunk owns one square. NeoForge also shares a single physical ticket between
 * overlapping squares. Never remove vanilla /forceload or another controller's tickets.
 */
public final class ActiveChunks {
    private static final TicketController AUTO = new TicketController(
            Identifier.fromNamespaceAndPath("ic2","working_machines"), ActiveChunks::restore);
    private static final Map<ServerLevel,ActiveChunks> LEVELS = new WeakHashMap<>();
    private static final ModConfigSpec CONFIG;
    private static final ModConfigSpec.IntValue RADIUS, GRACE, BUDGET;
    static {
        var b = new ModConfigSpec.Builder();
        b.push("machines");
        RADIUS = b.comment("Radius in chunks around a working machine. 1 = 3x3. 0 = center only. -1 = disabled.")
            .defineInRange("activeChunkRadius", 1, -1, 4);
        GRACE = b.comment("Release after this many idle ticks. Breaking the last owner releases the square immediately.")
            .defineInRange("idleTicks", 40, 20, 1200);
        BUDGET = b.comment("Maximum new, previously unloaded neighbor chunks to activate per dimension per tick.")
            .defineInRange("newChunksPerTick", 2, 1, 64);
        b.pop();
        CONFIG = b.build();
    }
    private static final class Area {
        final BlockPos key;
        final Long2LongOpenHashMap active = new Long2LongOpenHashMap();
        final LongOpenHashSet held = new LongOpenHashSet();
        final ArrayDeque<Long> pending = new ArrayDeque<>();
        long restoringUntil, maxWait;
        int radius = -2;
        Area(long center) {
            key = new BlockPos((ChunkPos.getX(center)<<4)+8,0,(ChunkPos.getZ(center)<<4)+8);
        }
    }

    private final Map<Long,Area> areas = new HashMap<>();
    private long now;

    private ActiveChunks() {}

    static void register(IEventBus bus,ModContainer mod) {
        WorkArea.register(bus);
        mod.registerConfig(ModConfig.Type.LOCAL,CONFIG,"ic2-chunks.toml");
        bus.addListener((RegisterTicketControllersEvent event)->event.register(AUTO));
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post event)->{
            if (event.getLevel() instanceof ServerLevel level) {
                var state=LEVELS.get(level);
                if(state!=null)state.advance(level);
            }
        });
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event)->{
            if(event.getLevel() instanceof ServerLevel level)LEVELS.remove(level);
        });
    }
    private static int radius(){return CONFIG.isLoaded()?RADIUS.get():1;}
    public static boolean enabled(){return radius()>=0;}
    static int budget(){return CONFIG.isLoaded()?BUDGET.get():2;}
    /** NeoForge's persistent controller synchronously resolves getChunk when a ticket is first added.
     * hasChunk only tests the ticket level. Wait for a real LevelChunk before using the controller. */
    public static boolean prepare(ServerLevel level,long key){return WorkArea.prepare(level,key);}
    public static int preparing(ServerLevel level){return WorkArea.pending(level);}
    private static ActiveChunks state(ServerLevel level) {
        return LEVELS.computeIfAbsent(level,unused->new ActiveChunks());
    }

    /** Called only by the logical server on real work, never for a merely placed or idle block. */
    public static void working(ServerLevel level,BlockPos pos) {
        if(radius()<0)return;
        var state=state(level);
        long center=ChunkPos.pack(pos);
        Area area=state.areas.computeIfAbsent(center,Area::new);
        area.active.put(pos.asLong(),state.now+(CONFIG.isLoaded()?GRACE.get():40));
        area.restoringUntil=0;
    }
    public static void removed(Level level,BlockPos pos) {
        if(!(level instanceof ServerLevel server))return;
        var state=LEVELS.get(server);
        if(state==null)return;
        var area=state.areas.get(ChunkPos.pack(pos));
        if(area!=null)area.active.remove(pos.asLong());
    }
    private static boolean within(long center,long other,int r) {
        return Math.abs((long)ChunkPos.getX(center)-ChunkPos.getX(other))<=r
            && Math.abs((long)ChunkPos.getZ(center)-ChunkPos.getZ(other))<=r;
    }
    private static void restore(ServerLevel level,TicketHelper helper) {
        // This runs before the saved chunks are loaded. Never read world blocks in this callback.
        // Leave a short window for real machines to resume. Abandoned areas then expire automatically.
        int r=radius();
        for (var entry:helper.getBlockTickets().entrySet()) {
            var owner=entry.getKey();
            long center=ChunkPos.pack(owner);
            var area=new Area(center);
            if(r<0 || !owner.equals(area.key)) {helper.removeAllTickets(owner);continue;}
            for(long chunk:entry.getValue().naturalSpawning())helper.removeTicket(owner,chunk,true);
            for(long chunk:entry.getValue().normal()) {
                if(within(center,chunk,r) && ChunkPos.unpack(chunk).isValid())area.held.add(chunk);
                else helper.removeTicket(owner,chunk,false);
            }
            if(!area.held.isEmpty()) {
                var state=state(level);
                area.restoringUntil=state.now+100;
                area.maxWait=state.now+2400;
                state.areas.put(center,area);
            }
        }
        for(var id:helper.getEntityTickets().keySet())helper.removeAllTickets(id);
    }
    private static void queue(ServerLevel level,Area area,long center,int r) {
        area.pending.clear();
        area.radius=r;
        for(var it=area.held.iterator();it.hasNext();) {
            long h=it.nextLong();
            if(!within(center,h,r) || !level.getWorldBorder().isWithinBounds(ChunkPos.unpack(h))) {
                AUTO.forceChunk(level,area.key,ChunkPos.getX(h),ChunkPos.getZ(h),false,false);
                it.remove();
            }
        }
        for(int ring=0;ring<=r;ring++)
            for(int dz=-ring;dz<=ring;dz++)for(int dx=-ring;dx<=ring;dx++) {
                if(Math.max(Math.abs(dx),Math.abs(dz))!=ring)continue;
                ChunkPos target=new ChunkPos(ChunkPos.getX(center)+dx,ChunkPos.getZ(center)+dz);
                if(target.isValid() && !area.held.contains(target.pack()) && level.getWorldBorder().isWithinBounds(target))
                    area.pending.add(target.pack());
            }
    }
    private void advance(ServerLevel level) {
        now++;
        int r=radius();
        for(var iter=areas.entrySet().iterator();iter.hasNext();) {
            var entry=iter.next();
            var area=entry.getValue();
            for(var it=area.active.values().iterator();it.hasNext();)if(it.nextLong()<=now)it.remove();
            // A loaded chunk can still be waiting for entity data. Its block entities cannot
            // renew tickets until this stage finishes. Bound the wait in case of bad world data.
            if(area.restoringUntil>0 && now<area.maxWait &&
                !level.isPositionTickingWithEntitiesLoaded(entry.getKey()))area.restoringUntil=now+100;
            if(r<0 || area.active.isEmpty() && area.restoringUntil<=now) {
                for(long h:area.held)AUTO.forceChunk(level,area.key,ChunkPos.getX(h),ChunkPos.getZ(h),false,false);
                iter.remove();
                continue;
            }
            if(area.active.isEmpty())continue;
            if(area.radius!=r || now%200==0)queue(level,area,entry.getKey(),r);
            if(area.pending.isEmpty())continue;
            for(var queue=area.pending.iterator();queue.hasNext();) {
                long code=queue.next();
                if(!prepare(level,code))continue;
                int x=ChunkPos.getX(code),z=ChunkPos.getZ(code);
                // Natural spawning remains disabled. Block entities and scheduled ticks run normally.
                AUTO.forceChunk(level,area.key,x,z,true,false);
                area.held.add(code);
                queue.remove();
            }
        }
    }
    public static int heldByCenter(ServerLevel level,BlockPos pos) {
        var state=LEVELS.get(level);
        if(state==null)return 0;
        var area=state.areas.get(ChunkPos.pack(pos));
        return area==null?0:area.held.size();
    }
}
