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

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

/** Index by chunk, because collisions and block notifications are both hot paths.
 * Each map belongs to the logical thread that owns the corresponding level. */
public final class Gantry {
    private static final Map<Level,Long2ObjectOpenHashMap<Set<Quarry>>> byLevel=new java.util.concurrent.ConcurrentHashMap<>();
    static void unload(Level level){byLevel.remove(level);}
    static void index(Quarry q,boolean add){
        Level level=q.getLevel();Area area=q.frame();
        if(level==null||area==null)return;
        var index=add?byLevel.computeIfAbsent(level,l->new Long2ObjectOpenHashMap<>()):byLevel.get(level);
        if(index==null)return;
        for(int x=area.min().getX()>>4;x<=area.max().getX()>>4;x++)
            for(int z=area.min().getZ()>>4;z<=area.max().getZ()>>4;z++){
                long key=ChunkPos.pack(x,z);var entries=index.get(key);
                if(add){
                    if(entries==null)index.put(key,entries=new HashSet<>());
                    entries.add(q);
                }else if(entries!=null){
                    entries.remove(q);if(entries.isEmpty())index.remove(key);
                }
            }
        if(index.isEmpty())byLevel.remove(level,index);
    }
    public static void update(ServerLevel w,BlockPos pos){
        Construction.notice(w,pos);
        var index=byLevel.get(w);if(index==null)return;
        var entries=index.get(ChunkPos.pack(pos));if(entries==null)return;
        for(var q:entries)if(!q.isRemoved())q.notice(w,pos);
    }
    public static List<VoxelShape> collide(Level level,AABB box,List<VoxelShape> base){
        var index=byLevel.get(level);if(index==null)return base;
        int x0=net.minecraft.util.Mth.floor(box.minX)>>4,x1=net.minecraft.util.Mth.floor(box.maxX)>>4;
        int z0=net.minecraft.util.Mth.floor(box.minZ)>>4,z1=net.minecraft.util.Mth.floor(box.maxZ)>>4;
        if(x1-x0>128||z1-z0>128)return base;
        ArrayList<VoxelShape> result=null;
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){
            var entries=index.get(ChunkPos.pack(x,z));if(entries==null)continue;
            for(var q:entries){
                if(q.isRemoved()||Math.max(x0,q.frame().min().getX()>>4)!=x||Math.max(z0,q.frame().min().getZ()>>4)!=z)continue;
                for(var shape:q.collision())if(shape.bounds().intersects(box)){
                    if(result==null)result=new ArrayList<>(base);
                    result.add(shape);
                }
            }
        }
        return result==null?base:result;
    }
    private Gantry(){}
}
