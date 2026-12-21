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


import net.minecraft.world.level.ChunkPos;
import it.unimi.dsi.fastutil.longs.*;

/** A 2D zone is sparse in chunk space, with four words for every 16 x 16 island. */
public final class Zone {
    private final Long2ObjectOpenHashMap<long[]> chunks=new Long2ObjectOpenHashMap<>();
    private int count;
    public Zone(){}
    public Zone(long[] data){
        if(data.length%5!=0)throw new IllegalArgumentException("Invalid zone");
        for(int i=0;i<data.length;i+=5){
            long k=data[i];if(chunks.containsKey(k)||!ChunkPos.unpack(k).isValid())continue;
            var words=Arrays.copyOfRange(data,i+1,i+5);
            if((words[0]|words[1]|words[2]|words[3])==0)continue;
            chunks.put(k,words);for(long w:words)count+=Long.bitCount(w);
        }
    }
    public int count(){return count;}
    public int chunks(){return chunks.size();}
    public boolean empty(){return count==0;}
    private static long key(int x,int z){return ChunkPos.pack(x>>4,z>>4);}
    private static int cell(int x,int z){return (z&15)<<4|(x&15);}
    public boolean get(int x,int z){
        var a=chunks.get(key(x,z));if(a==null)return false;
        int n=cell(x,z);return (a[n>>>6]&(1L<<n))!=0;
    }
    public boolean contains(Vec3 v){return get((int)Math.floor(v.x),(int)Math.floor(v.z));}
    public void set(int x,int z,boolean value){
        long k=key(x,z);var a=chunks.get(k);
        if(a==null){
            if(!value)return;
            chunks.put(k,a=new long[4]);
        }
        int n=cell(x,z);int word=n>>>6;long bit=1L<<n;
        if(((a[word]&bit)!=0)==value)return;
        a[word]^=bit;count+=value?1:-1;
        if(!value&&(a[0]|a[1]|a[2]|a[3])==0)chunks.remove(k);
    }
    public void rect(int x,int z,int toX,int toZ,boolean add){
        paint(x,z,toX,toZ,add,Integer.MAX_VALUE);
    }
    /** Fill in 64-bit spans, reserving room for the whole rectangle before changing a cell. */
    int paint(int x,int z,int toX,int toZ,boolean add,int capacity){
        int x0=Math.min(x,toX),x1=Math.max(x,toX),z0=Math.min(z,toZ),z1=Math.max(z,toZ);
        if((long)x1-x0>4096||(long)z1-z0>4096)throw new IllegalArgumentException("Zone rectangle too large");
        if(x0==x1||z0==z1)return 0;
        int left=x0>>4,right=(x1-1)>>4,top=z0>>4,bottom=(z1-1)>>4;
        if(add&&capacity-chunks.size()<(right-left+1)*(bottom-top+1)){
            int needed=chunks.size();
            for(int j=top;j<=bottom;j++)for(int i=left;i<=right;i++)
                if(!chunks.containsKey(ChunkPos.pack(i,j))&&++needed>capacity)return -1;
        }
        int before=count;
        for(int j=top;j<=bottom;j++){
            int lower=Math.max(z0-(j<<4),0),upper=Math.min(z1-(j<<4),16);
            for(int i=left;i<=right;i++){
                long k=ChunkPos.pack(i,j);var words=chunks.get(k);
                if(words==null){
                    if(!add)continue;
                    chunks.put(k,words=new long[4]);
                }
                int lo=Math.max(x0-(i<<4),0),hi=Math.min(x1-(i<<4),16);
                long mask=(((1L<<hi)-1)^((1L<<lo)-1))*0x0001000100010001L;
                for(int w=lower/4;w<=(upper-1)/4;w++){
                    int start=16*Math.max(lower-4*w,0),end=16*Math.min(upper-4*w,4);
                    long bits=mask&(-1L<<start)&(-1L>>>(64-end));
                    long old=words[w],next=add?old|bits:old&~bits;
                    words[w]=next;count+=Long.bitCount(next)-Long.bitCount(old);
                }
                if(!add&&(words[0]|words[1]|words[2]|words[3])==0)chunks.remove(k);
            }
        }
        return count==before?0:1;
    }
    /** Entries for changed islands in the visible region, including four zeros on removal.
     * Coordinates are chunk indices relative to the planner, independent of world alignment. */
    public long[] changes(Zone previous,int left,int top,int right,int bottom){
        if(left>right||top>bottom||(long)right-left>18||(long)bottom-top>18)
            throw new IllegalArgumentException("Zone view outside range");
        if(empty()&&previous.empty())return EMPTY;
        var delta=new LongArrayList();
        for(int j=top;j<=bottom;j++)for(int i=left;i<=right;i++){
            long key=ChunkPos.pack(i,j);var words=chunks.get(key);
            if(words!=null&&!Arrays.equals(words,previous.chunks.get(key))){
                delta.add(key);for(long w:words)delta.add(w);
            }
        }
        for(var it=previous.chunks.keySet().iterator();it.hasNext();){
            long k=it.nextLong();int i=ChunkPos.getX(k),j=ChunkPos.getZ(k);
            if(i<left||i>right||j<top||j>bottom||!chunks.containsKey(k)){
                delta.add(k);for(int n=0;n<4;n++)delta.add(0L);
            }
        }
        return delta.isEmpty()?EMPTY:delta.toLongArray();
    }
    private static final long[] EMPTY=new long[0];
    public void patch(long[] changes){
        if(changes.length%5!=0||changes.length>5*2*19*19)throw new IllegalArgumentException("Invalid layer delta");
        for(int i=0;i<changes.length;i+=5){
            long k=changes[i];var old=chunks.remove(k);
            if(old!=null)for(long v:old)count-=Long.bitCount(v);
            if((changes[i+1]|changes[i+2]|changes[i+3]|changes[i+4])==0)continue;
            var words=Arrays.copyOfRange(changes,i+1,i+5);chunks.put(k,words);
            for(long v:words)count+=Long.bitCount(v);
        }
    }
    public long[] data(){
        var values=new long[chunks.size()*5];var keys=chunks.keySet().toLongArray();Arrays.sort(keys);
        int i=0;
        for(long key:keys){
            values[i++]=key;System.arraycopy(chunks.get(key),0,values,i,4);i+=4;
        }
        return values;
    }
    @FunctionalInterface public interface Cell{void at(int x,int z);}
    public void forEach(Cell f){
        for(var e:chunks.long2ObjectEntrySet()){
            int x=ChunkPos.getX(e.getLongKey())<<4,z=ChunkPos.getZ(e.getLongKey())<<4;
            for(int i=0;i<4;i++){
                long bits=e.getValue()[i];
                while(bits!=0){
                    int next=(i<<6)+Long.numberOfTrailingZeros(bits);
                    f.at(x+(next&15),z+(next>>>4));bits&=bits-1;
                }
            }
        }
    }
    public Zone shift(int x,int z){
        var result=new Zone();forEach((a,b)->result.set(a+x,b+z,true));return result;
    }
    public double distanceSquared(BlockPos p){
        double[] min={Double.POSITIVE_INFINITY};forEach((x,z)->{
            double dx=p.getX()-x,dz=p.getZ()-z;min[0]=Math.min(min[0],dx*dx+dz*dz);
        });return min[0];
    }
    public BlockPos random(RandomSource random){
        if(count==0)return null;
        int pick=random.nextInt(count);
        for(var e:chunks.long2ObjectEntrySet())for(int i=0;i<4;i++){
            long bits=e.getValue()[i];int n=Long.bitCount(bits);
            if(pick>=n){pick-=n;continue;}
            while(pick-->0)bits&=bits-1;
            int k=64*i+Long.numberOfTrailingZeros(bits);
            return new BlockPos((ChunkPos.getX(e.getLongKey())<<4)+(k&15),0,(ChunkPos.getZ(e.getLongKey())<<4)+(k>>4));
        }
        return null;
    }
}
