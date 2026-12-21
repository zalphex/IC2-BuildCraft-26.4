package industry.ic2;

import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;

/** Direction is the output face on the supplier. Kinetic and thermal power are not interchangeable. */
public interface Drive {
    enum Kind { HU, KU }
    int bandwidth(Kind kind,Direction side);
    int draw(Kind kind,Direction side,int requested,boolean simulate);
    static Drive at(ServerLevel level,BlockPos origin,Direction dir) {
        BlockPos at=origin.relative(dir);
        return level.isLoaded(at)&&level.getBlockEntity(at) instanceof Drive drive?drive:null;
    }
    static int heat(ServerLevel world,BlockPos pos,Direction face,int requested) {
        var source=at(world,pos,face);
        return source==null||requested<=0?0:source.draw(Kind.HU,face.getOpposite(),requested,false);
    }
}
