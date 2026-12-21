package industry.buildcraft;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.*;
import net.minecraft.core.BlockPos;

/** Per-dimension spatial index, also covering unloaded markers. The sequence reproduces
 * the iteration order of the saved map, including ties on a connector's aiming ray. */
final class MarkerIndex {
    static final int SHIFT=6;
    record Pin(BlockPos point,boolean path,long sequence){}
    private final Map<BlockPos,Pin> all=new LinkedHashMap<>();
    private final Long2ObjectOpenHashMap<Set<Pin>> cells=new Long2ObjectOpenHashMap<>();
    private long next;

    private static long key(BlockPos p){
        return BlockPos.asLong(p.getX()>>SHIFT,p.getY()>>SHIFT,p.getZ()>>SHIFT);
    }
    Boolean get(BlockPos p){
        var pin=all.get(p);
        return pin==null?null:pin.path;
    }
    boolean containsKey(BlockPos p){return all.containsKey(p);}
    Set<BlockPos> keySet(){return all.keySet();}
    long[] save(boolean path){
        return all.values().stream().filter(p->p.path==path).mapToLong(p->p.point.asLong()).toArray();
    }
    void put(BlockPos pos,boolean path){
        var point=pos.immutable();
        var pin=new Pin(point,path,next++);
        var old=all.put(point,pin);
        var cell=cells.computeIfAbsent(key(point),k->new HashSet<>());
        if(old!=null)cell.remove(old);
        cell.add(pin);
    }
    Pin remove(BlockPos p){
        var pin=all.remove(p);
        if(pin!=null){
            long k=key(p);
            var cell=cells.get(k);
            cell.remove(pin);
            if(cell.isEmpty())cells.remove(k);
        }
        return pin;
    }
    List<Pin> around(BlockPos center,int r,boolean pathsOnly){
        if(all.isEmpty()||r<0)return List.of();
        var result=new ArrayList<Pin>();
        long r2=(long)r*r;
        int span=(r>>(SHIFT-1))+2;
        if(r>2048||all.size()<=(long)span*span*span){
            for(var p:all.values())if((!pathsOnly||p.path)&&center.distSqr(p.point)<=r2)result.add(p);
            return result;
        }
        int x=center.getX(),y=center.getY(),z=center.getZ();
        for(int i=(x-r)>>SHIFT;i<=(x+r)>>SHIFT;i++)
            for(int j=(y-r)>>SHIFT;j<=(y+r)>>SHIFT;j++)
                for(int k=(z-r)>>SHIFT;k<=(z+r)>>SHIFT;k++){
                    var cell=cells.get(BlockPos.asLong(i,j,k));
                    if(cell==null)continue;
                    for(var pin:cell)if((!pathsOnly||pin.path)&&center.distSqr(pin.point)<=r2)result.add(pin);
                }
        result.sort(Comparator.comparingLong(Pin::sequence));
        return result;
    }
}
