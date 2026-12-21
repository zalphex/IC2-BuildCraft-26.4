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


/** Owner progress is shared by pumps drawing from the same large oil field. */
public final class OilSpring extends Station {
    private int total;
    private record Progress(int sources,long tick){}
    private static final Progress NONE=new Progress(0,-1);
    private final Map<UUID,Progress> pumped=new HashMap<>();
    OilSpring(BlockPos p,BlockState s){super(p,s,0);}
    public int total(){return total;}
    public int pumped(UUID owner){return pumped.getOrDefault(owner,NONE).sources;}
    public long lastPumpTick(UUID owner){return pumped.getOrDefault(owner,NONE).tick;}
    public void sources(int count){total=Math.max(0,count);setChanged();}
    void take(Bore bore,BlockPos source){
        if(bore.owner==null||total==0)return;
        // A spring can replenish the block immediately above it. Count all
        // successful extractions, including those after the original deposit.
        int n=Math.clamp(1L+pumped(bore.owner),1,Integer.MAX_VALUE);
        pumped.put(bore.owner,new Progress(n,level.getGameTime()));
        if(n>=7L*total/8&&source.equals(worldPosition.above()))Milestones.grant(bore,"black_gold");
        setChanged();
    }
    static BlockPos nearest(ServerLevel w,BlockPos p){
        var base=p.atY(w.getMinY());double best=Double.POSITIVE_INFINITY;BlockPos found=null;
        for(int x=(p.getX()-10)>>4;x<=(p.getX()+10)>>4;x++)for(int z=(p.getZ()-10)>>4;z<=(p.getZ()+10)>>4;z++){
            var chunk=w.getChunkSource().getChunkNow(x,z);if(chunk==null)continue;
            for(var be:chunk.getBlockEntities().values())if(be instanceof OilSpring node&&!node.isRemoved()){
                var candidate=node.getBlockPos();
                if(candidate.getY()!=base.getY()||Math.abs(candidate.getX()-p.getX())>10||Math.abs(candidate.getZ()-p.getZ())>10)continue;
                double d=base.distSqr(candidate);
                if(d<best){best=d;found=candidate;}
            }
        }
        return found;
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        total=Math.max(0,in.getIntOr("Total",0));pumped.clear();
        for(var item:in.listOrEmpty("Pumped",CompoundTag.CODEC)){
            UUID owner=new UUID(item.getLongOr("Most",0),item.getLongOr("Least",0));
            pumped.put(owner,new Progress(Math.max(item.getIntOr("Sources",0),0),item.getLongOr("LastPumpTick",-1)));
        }
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);out.putInt("Total",total);
        var counts=out.list("Pumped",CompoundTag.CODEC);
        pumped.forEach((key,data)->{
            var entry=new CompoundTag();entry.putLong("Most",key.getMostSignificantBits());
            entry.putLong("Least",key.getLeastSignificantBits());entry.putInt("Sources",data.sources);
            entry.putLong("LastPumpTick",data.tick);counts.add(entry);
        });
    }
}
