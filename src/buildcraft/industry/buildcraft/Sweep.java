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

/** Constant-memory form of BoxIterator. The innermost direction reverses every row.
 * The next axis reverses each layer, keeping consecutive positions face adjacent. */
public final class Sweep {
    private final Area box;
    private final boolean xFirst,positiveA,positiveB;
    private final int width,depth;
    public Sweep(Area area,BlockPos origin){
        long seed=((long)(origin.getX()&65535))|((long)(origin.getY()&65535)<<16)|(origin.getZ()&65535L);
        var random=new Random(seed);box=area;
        xFirst=random.nextBoolean();positiveA=random.nextBoolean();positiveB=random.nextBoolean();
        width=xFirst?area.width():area.depth();depth=xFirst?area.depth():area.width();
    }
    private static int axis(int offset,int size,boolean positive,long row){
        return positive==((row&1)==0)?offset:size-offset-1;
    }
    public BlockPos at(long n){
        long row=n/width;
        int layer=(int)(row/depth);
        int a=axis((int)(n%width),width,positiveA,row);
        int b=axis((int)(row%depth),depth,positiveB,layer);
        return new BlockPos(box.min().getX()+(xFirst?a:b),box.max().getY()-layer,box.min().getZ()+(xFirst?b:a));
    }
    public long index(BlockPos point){
        int layer=box.max().getY()-point.getY(),x=point.getX()-box.min().getX(),z=point.getZ()-box.min().getZ();
        long row=(long)layer*depth+axis(xFirst?z:x,depth,positiveB,layer);
        return row*width+axis(xFirst?x:z,width,positiveA,row);
    }
}
