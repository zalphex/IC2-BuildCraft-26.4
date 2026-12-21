package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import static industry.ic2.Stacks.*;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.world.chunk.*;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** The original powered loader has its own selectable 9x9 grid. No free automatic square here. */
public final class ChunkLoader extends IndustrialMachine {
    private static final TicketController MANUAL=new TicketController(Identifier.parse("ic2:chunk_loader"),ChunkLoader::restore);
    private static final Map<ServerLevel,Map<BlockPos,Pending>> RESTORE=new WeakHashMap<>();
    private record Pending(LongOpenHashSet tickets,long until){}
    private static final int LIMIT=25;
    private static final int[] BATTERY={DISCHARGE};
    private final LongOpenHashSet selected=new LongOpenHashSet();
    private final LongOpenHashSet held=new LongOpenHashSet();
    private boolean applied,checked;
    ChunkLoader(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);
        selected.add(ChunkPos.pack(pos));
    }
    static void register(IEventBus bus){
        bus.addListener((RegisterTicketControllersEvent event)->event.register(MANUAL));
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event)->{
            if(event.getLevel() instanceof ServerLevel level)RESTORE.remove(level);
        });
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post event)->{
            if(!(event.getLevel() instanceof ServerLevel level))return;
            var map=RESTORE.get(level);
            if(map==null)return;
            map.entrySet().removeIf(entry->{
                BlockPos pos=entry.getKey();
                if(level.getGameTime()<entry.getValue().until&&!level.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(pos)))return false;
                if(level.isLoaded(pos)&&level.getBlockEntity(pos) instanceof ChunkLoader loader){
                    loader.held.addAll(entry.getValue().tickets);loader.applied=false;
                }else for(long code:entry.getValue().tickets)force(level,pos,code,false);
                return true;
            });
            if(map.isEmpty())RESTORE.remove(level);
        });
    }
    private static boolean near(long center,long other){
        return Math.abs((long)ChunkPos.getX(center)-ChunkPos.getX(other))<=4&&Math.abs((long)ChunkPos.getZ(center)-ChunkPos.getZ(other))<=4;
    }
    private static void restore(ServerLevel world,TicketHelper helper){
        for(var entry:helper.getBlockTickets().entrySet()){
            var pos=entry.getKey();
            long home=ChunkPos.pack(pos);
            if(!entry.getValue().normal().contains(home)){helper.removeAllTickets(pos);continue;}
            for(long code:entry.getValue().naturalSpawning())helper.removeTicket(pos,code,true);
            var held=new LongOpenHashSet();
            for(long code:entry.getValue().normal()){
                if(near(home,code)&&ChunkPos.unpack(code).isValid())held.add(code);else helper.removeTicket(pos,code,false);
            }
            RESTORE.computeIfAbsent(world,k->new HashMap<>()).put(pos,new Pending(held,world.getGameTime()+2400));
        }
        for(var id:helper.getEntityTickets().keySet())helper.removeAllTickets(id);
    }
    private static void force(ServerLevel world,BlockPos pos,long code,boolean add){
        MANUAL.forceChunk(world,pos,ChunkPos.getX(code),ChunkPos.getZ(code),add,false);
    }
    private long relativeChunk(int x,int z){
        var main=ChunkPos.unpack(ChunkPos.pack(worldPosition));
        return new ChunkPos(main.x()+x,main.z()+z).pack();
    }
    public boolean selected(int x,int z){return selected.contains(relativeChunk(x,z));}
    public int count(){return selected.size();}
    public int held(){return held.size();}
    @Override public int[] getSlotsForFace(Direction side){return BATTERY;}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack s,Direction face){return slot==DISCHARGE&&Charge.get(s)==0;}
    @Override protected void renew(ServerLevel level){}
    @Override public void action(int event,Player p){
        if(event<0||event>255)return;
        int x=(event&15)-8,z=((event>>4)&15)-8;
        if(Math.max(Math.abs(x),Math.abs(z))>4||(x==0&&z==0))return;
        long code=relativeChunk(x,z);
        var chunk=ChunkPos.unpack(code);
        if(!selected.remove(code)){
            if(!chunk.isValid()||selected.size()>=LIMIT||level==null||!level.getWorldBorder().isWithinBounds(chunk))return;
            selected.add(code);
        }
        applied=false;setChanged();
    }
    private void pending(ServerLevel level){
        if(checked)return;
        checked=true;
        var map=RESTORE.get(level);
        if(map!=null){
            var record=map.remove(worldPosition);
            if(record!=null)held.addAll(record.tickets);
        }
    }
    private void update(ServerLevel world,boolean on){
        if(on&&applied||!on&&held.isEmpty())return;
        for(var it=held.iterator();it.hasNext();){
            long code=it.nextLong();
            if(!on||!selected.contains(code)){force(world,worldPosition,code,false);it.remove();}
        }
        applied=on;
        if(on)for(long code:selected)if(!held.contains(code)&&world.getWorldBorder().isWithinBounds(ChunkPos.unpack(code))){
            if(!ActiveChunks.prepare(world,code)){applied=false;continue;}
            force(world,worldPosition,code,true);held.add(code);
        }
    }
    @Override boolean perform(ServerLevel server){
        pending(server);
        double charge=selected.size()*Balance.CHUNK_COST.get()+fraction;
        int due=(int)(charge+1E-9);
        boolean on=useEnergy(due);
        if(on)fraction=Math.max(0,charge-due);
        update(server,on);
        return on;
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState s){
        if(level instanceof ServerLevel world){pending(world);update(world,false);}
        super.preRemoveSideEffects(pos,s);
    }
    private long bits(int segment){
        long result=0;
        for(int i=segment*63;i<Math.min(81,segment*63+63);i++)
            if(selected(i%9-4,i/9-4))result|=1L<<(i%63);
        return result;
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);out.putLong("Chunks0",bits(0));out.putLong("Chunks1",bits(1));
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        selected.clear();selected.add(ChunkPos.pack(worldPosition));
        long a=in.getLongOr("Chunks0",0),b=in.getLongOr("Chunks1",0);
        for(int i=0;i<81&&selected.size()<LIMIT;i++)
            if(((i<63?a:b)&1L<<(i%63))!=0)selected.add(relativeChunk(i%9-4,i/9-4));
        applied=false;
    }
}
