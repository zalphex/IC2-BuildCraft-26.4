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

/** Inclusive block bounds for BuildCraft landmarks, snapshots, quarries and selectable regions. */
public record Area(BlockPos min,BlockPos max) {
    public static final com.mojang.serialization.Codec<Area> CODEC=BlockPos.CODEC.listOf(2,2).xmap(
        points->of(points.getFirst(),points.getLast()),a->List.of(a.min,a.max));
    public Area{
        min=min.immutable();max=max.immutable();
        if(min.getX()>max.getX()||min.getY()>max.getY()||min.getZ()>max.getZ())throw new IllegalArgumentException("Unordered bounds");
    }
    public static Area of(BlockPos a,BlockPos b){
        return new Area(new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ())),
            new BlockPos(Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ())));
    }
    public static Area around(Collection<BlockPos> positions){
        Area result=null;
        for(var p:positions)result=result==null?new Area(p,p):result.include(p);
        return result;
    }
    public Area include(BlockPos p){
        return new Area(of(min,p).min,of(max,p).max);
    }
    public int width(){return max.getX()-min.getX()+1;}
    public int height(){return max.getY()-min.getY()+1;}
    public int depth(){return max.getZ()-min.getZ()+1;}
    public long volume(){return (long)width()*height()*depth();}
    public int size(Direction.Axis axis){return axis.choose(width(),height(),depth());}
    public int low(Direction.Axis axis){return axis.choose(min.getX(),min.getY(),min.getZ());}
    public int high(Direction.Axis axis){return axis.choose(max.getX(),max.getY(),max.getZ());}
    public boolean contains(BlockPos p){
        return p.getX()>=min.getX()&&p.getX()<=max.getX()&&p.getY()>=min.getY()&&p.getY()<=max.getY()&&p.getZ()>=min.getZ()&&p.getZ()<=max.getZ();
    }
    public int boundaries(BlockPos p){
        return (p.getX()==min.getX()||p.getX()==max.getX()?1:0)+(p.getY()==min.getY()||p.getY()==max.getY()?1:0)
            +(p.getZ()==min.getZ()||p.getZ()==max.getZ()?1:0);
    }
    public boolean edge(BlockPos p){return contains(p)&&boundaries(p)>=2;}
    public boolean corner(BlockPos p){return boundaries(p)==3;}
    public Area move(BlockPos delta){return new Area(min.offset(delta),max.offset(delta));}
    public Area expand(int amount){return new Area(min.offset(-amount,-amount,-amount),max.offset(amount,amount,amount));}
    public AABB bounds(){return new AABB(min.getX(),min.getY(),min.getZ(),max.getX()+1,max.getY()+1,max.getZ()+1);}
    public BlockPos corner(int mask){
        return new BlockPos((mask&1)==0?min.getX():max.getX(),(mask&2)==0?min.getY():max.getY(),(mask&4)==0?min.getZ():max.getZ());
    }
    public BlockPos opposite(BlockPos point){
        return new BlockPos(point.getX()==min.getX()?max.getX():min.getX(),point.getY()==min.getY()?max.getY():min.getY(),
            point.getZ()==min.getZ()?max.getZ():min.getZ());
    }
    public Set<BlockPos> corners(){
        Set<BlockPos> points=new LinkedHashSet<>();for(int i=0;i<8;i++)points.add(corner(i));return points;
    }
    public BlockPos at(long index){
        long slab=index/width();
        return min.offset((int)(index%width()),(int)(slab/depth()),(int)(slab%depth()));
    }
    int chunkCount(){return ((max.getX()>>4)-(min.getX()>>4)+1)*((max.getZ()>>4)-(min.getZ()>>4)+1);}
    Area section(int i){
        int columns=(max.getX()>>4)-(min.getX()>>4)+1;
        int x=((min.getX()>>4)+i%columns)<<4,z=((min.getZ()>>4)+i/columns)<<4;
        return new Area(new BlockPos(Math.max(x,min.getX()),min.getY(),Math.max(z,min.getZ())),
            new BlockPos(Math.min(x+15,max.getX()),max.getY(),Math.min(z+15,max.getZ())));
    }
    public String dimensions(){return width()+" × "+height()+" × "+depth();}
    public BlockPos front(Direction face){
        var c=min.offset((width()-1)/2,(height()-1)/2,(depth()-1)/2);
        return c.relative(face,face.getAxisDirection()==Direction.AxisDirection.POSITIVE?
            (size(face.getAxis())/2):((size(face.getAxis())-1)/2));
    }
}
