package industry.ic2;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Observe only positions with an open EU reader. A completed tick includes all input packets and outputs. */
final class Meter implements AutoCloseable {
    private static final WeakHashMap<ServerLevel,Map<Long,Tap>> TAPS=new WeakHashMap<>();
    private final ServerLevel level;
    private final BlockPos pos;
    private final Tap tap;
    private long next;
    private int mode,count,min,max;
    private long total;
    private boolean closed;

    static final class Tap {
        private int users;
        private final long[] times={Long.MIN_VALUE,Long.MIN_VALUE};
        private final int[][] readings=new int[2][4];
        void record(long tick,int in,int out,int size){
            int k=(int)(tick&1);
            var r=readings[k];
            if(times[k]!=tick){times[k]=tick;Arrays.fill(r,0);}
            r[0]+=in;r[1]+=out;r[2]=r[0]-r[1];r[3]=Math.max(r[3],size);
        }
        int get(long tick,int mode){
            int k=(int)(tick&1);
            if(times[k]!=tick)return 0;
            int n=readings[k][mode];
            return mode!=3||n==0?n:(int)Math.ceil(Math.log(n/8.0)/Math.log(4.0));
        }
    }
    static Map<Long,Tap> observing(ServerLevel world){return TAPS.get(world);}
    static void send(Map<Long,Tap> observers,BlockPos pos,long tick,int in,int out,int size){
        var tap=observers.get(pos.asLong());
        if(tap!=null)tap.record(tick,in,out,size);
    }
    static boolean valid(ServerLevel world,BlockPos pos){
        if(!world.isLoaded(pos))return false;
        if(Foam.Covered.wire(world.getBlockState(pos)).getBlock() instanceof Conduit)return true;
        return world.getBlockEntity(pos) instanceof IndustrialMachine m&&(m.source||m.tier()>0||m.outputTier()>0||m instanceof Reactor);
    }
    Meter(ServerLevel level,BlockPos pos){
        this.level=level;this.pos=pos.immutable();
        tap=TAPS.computeIfAbsent(level,k->new HashMap<>()).computeIfAbsent(pos.asLong(),k->new Tap());
        tap.users++;next=level.getGameTime()+1;
    }
    boolean valid(){return !closed&&valid(level,pos);}
    void change(int id){
        if(id>=0&&id<4)mode=id;
        total=count=min=max=0;next=level.getGameTime()+1;
    }
    void poll(Readings d){
        long end=level.getGameTime();
        while(next<end){
            int n=tap.get(next++,mode);
            if(count==0)min=max=n;
            min=Math.min(min,n);max=Math.max(max,n);count++;total+=n;
        }
        d.put(Readings.MODE,mode);d.put(Readings.A,count);d.put(Readings.B,min);d.put(Readings.C,max);
        d.putDouble(Readings.D,count==0?0:total/(double)count);
    }
    public void close(){
        if(closed)return;
        closed=true;
        if(--tap.users==0){
            var group=TAPS.get(level);group.remove(pos.asLong());
            if(group.isEmpty())TAPS.remove(level);
        }
    }
}
