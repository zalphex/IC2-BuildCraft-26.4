package industry.buildcraft;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;

/** Disjoint intervals in the architect's serpentine scan order. Re-reading a cell
 * replaces its age, as in the original per-position client map. */
public final class ScanTrail {
    public static final int TICKS=50;
    public record Pass(int from,int to,long tick) {
        public Pass {
            if(from<0||to<=from||to-from>900)throw new IllegalArgumentException("Invalid scan range");
        }
        public int opacity(long now){return Math.clamp(TICKS-(now-tick),0,TICKS);}
        /** One partial row at either end, two partial layers and all interior layers.
         * Cover exactly the visited cells without iterating through the whole blueprint. */
        public void cuboids(Area box,Consumer<Area> output){
            if(to>box.volume())throw new IllegalArgumentException("Pass outside region");
            int width=box.width(),depth=box.depth(),layer=width*depth;
            for(int i=from;i<to;){
                int left=to-i;
                if(i%layer==0&&left>=layer){
                    int y=box.min().getY()+i/layer,count=left/layer;
                    output.accept(new Area(box.min().atY(y),box.max().atY(y+count-1)));
                    i+=layer*count;
                }else if(i%width==0&&left>=width){
                    int rows=Math.min(depth-(i/width)%depth,left/width);
                    var a=Snapshot.Scan.point(box,i);
                    var b=Snapshot.Scan.point(box,i+rows*width-1);
                    output.accept(new Area(new BlockPos(box.min().getX(),a.getY(),Math.min(a.getZ(),b.getZ())),
                        new BlockPos(box.max().getX(),b.getY(),Math.max(a.getZ(),b.getZ()))));
                    i+=rows*width;
                }else{
                    int count=Math.min(left,width-i%width);
                    output.accept(Area.of(Snapshot.Scan.point(box,i),Snapshot.Scan.point(box,i+count-1)));
                    i+=count;
                }
            }
        }
        public long pack(long now){return ((long)from<<16)|((long)(to-from)<<6)|Math.clamp(now-tick,0,63);}
    }
    private final List<Pass> recent=new ArrayList<>(TICKS);
    public void clear(){recent.clear();}
    public void read(long bits,long now,long volume){
        int from=(int)(bits>>>16),length=(int)((bits>>>6)&1023);
        int age=(int)(bits&63);
        if(age>=TICKS||from<0||length<1||length>900||from+(long)length>volume)return;
        record(from,from+length,now-age);
    }
    public void record(int from,int to,long now){
        var span=new Pass(from,to,now);
        int size=recent.size();
        for(int i=size-1;i>=0;i--){
            var old=recent.get(i);
            if(old.opacity(now)==0){recent.remove(i);continue;}
            if(old.to<=from||old.from>=to)continue;
            recent.remove(i);
            if(old.to>to)recent.add(i,new Pass(to,old.to,old.tick));
            if(old.from<from)recent.add(i,new Pass(old.from,from,old.tick));
        }
        recent.add(span);
    }
    public List<Pass> visible(long now){
        if(recent.isEmpty())return List.of();
        recent.removeIf(p->p.opacity(now)==0);
        return List.copyOf(recent);
    }
    public long[] snapshot(long now){
        var parts=visible(now);
        var packed=new long[parts.size()];
        for(int i=0;i<packed.length;i++)packed[i]=parts.get(i).pack(now);
        return packed;
    }
}
