package industry.ic2;

import java.util.function.Predicate;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;

/** Shared machine/fluid boundary, all volumes in mB. No chunk generation during neighbor queries. */
public final class Liquids {
    private static final Direction[] SIDES=Direction.values();
    public static int insert(ServerLevel world,BlockPos pos,Direction face,String fluid,int amount,boolean simulate){
        if(amount<=0||!world.isLoaded(pos))return 0;
        var target=Transport.fluids(world,pos,face);
        if(target==null)return 0;
        var resource=Transport.fluid(fluid);
        if(resource.isEmpty())return 0;
        try(var tx=net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()){
            int n=target.insert(resource,amount,tx);
            if(!simulate&&n>0)tx.commit();
            return n;
        }
    }
    public static int distribute(ServerLevel world,BlockPos start,String fluid,int amount,Predicate<Machine> filter){
        int left=amount;
        for(var dir:SIDES){
            var p=start.relative(dir);
            if(!world.isLoaded(p))continue;
            if(filter!=null&&(!(world.getBlockEntity(p) instanceof Machine m)||!filter.test(m)))continue;
            left-=insert(world,p,dir.getOpposite(),fluid,left,false);
            if(left==0)break;
        }
        return amount-left;
    }
}
