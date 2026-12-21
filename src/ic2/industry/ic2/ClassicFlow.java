package industry.ic2;


import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.*;

/**
 * Forge classic quanta, reconstructed on 26.4 scheduled fluid ticks. Level zero is the
 * sole drainable cell. The full 0..15 block property is authoritative even for fuels
 * with more than eight steps. Horizontal route selection is bounded by the liquid's
 * own slope distance and cannot demand additional chunks.
 */
final class ClassicFlow {
    private static final Direction[] SIDES={Direction.WEST,Direction.EAST,Direction.NORTH,Direction.SOUTH};
    private static final int WALL=10000;
    private final ServerLevel level;
    private final FluidCatalog.Liquid liquid;
    private final Block pool;
    private final Direction gravity,feed;
    private final int quanta,density;
    private ClassicFlow(ServerLevel level,FluidCatalog.Liquid liquid,Block pool){
        this.level=level;this.liquid=liquid;this.pool=pool;
        quanta=liquid.spec.rules().quanta();density=liquid.spec.density();
        gravity=density>0?Direction.DOWN:Direction.UP;
        feed=gravity.getOpposite();
    }
    static void flow(ServerLevel w,BlockPos pos,BlockState state,FluidCatalog.Liquid liquid){
        if(state.getBlock() instanceof LiquidBlock block&&block.fluid==liquid)
            new ClassicFlow(w,liquid,block).step(pos,state);
    }
    private BlockState state(BlockPos p){
        return !level.isOutsideBuildHeight(p)&&level.isLoaded(p)?level.getBlockState(p):Blocks.BARRIER.defaultBlockState();
    }
    private boolean feeds(BlockPos p){return state(p.relative(feed)).is(pool);}
    private int sourceDistance(BlockPos pos){
        if(feeds(pos))return 1;
        int n=quanta;
        for(var dir:SIDES){
            var p=pos.relative(dir);var s=state(p);
            if(!s.is(pool))continue;
            int k=s.getValue(LiquidBlock.LEVEL);
            if(k==0||k<quanta&&feeds(p))return 1;
            n=Math.min(n,k+1);
        }
        return n;
    }
    private boolean replace(BlockState s){
        if(s.isAir())return true;
        if(s.is(pool)||s.hasBlockEntity())return false;
        var f=s.getFluidState();
        if(!f.isEmpty()){
            // A waterlogged solid is not itself a replaceable pool.
            if(!(s.getBlock() instanceof LiquidBlock))return false;
            if(f.is(Fluids.WATER))return density>1000;
            if(f.is(Fluids.LAVA))return density>(liquid.spec.mod().equals("buildcraft")?9000:3000);
            if(f.getType() instanceof FluidCatalog.Liquid other)return density>other.spec.density();
            return false;
        }
        return s.canBeReplaced(liquid)&&!s.is(Blocks.STRUCTURE_VOID);
    }
    private boolean vertical(BlockPos p){
        var b=state(p.relative(gravity));
        return b.is(pool)||replace(b);
    }
    private boolean pass(BlockState s){return s.is(pool)?s.getValue(LiquidBlock.LEVEL)!=0:replace(s);}
    private boolean pour(BlockPos p,int step){
        var s=state(p);
        if(!replace(s))return false;
        if(!s.isAir()&&s.getFluidState().isEmpty()&&!s.is(Blocks.SNOW))Block.dropResources(s,level,p);
        return level.setBlockAndUpdate(p,pool.defaultBlockState().setValue(LiquidBlock.LEVEL,step));
    }
    private record Search(BlockPos p,int distance){}
    private int cost(BlockPos origin,BlockPos start){
        if(vertical(start))return 0;
        var visited=new HashSet<BlockPos>();visited.add(start);visited.add(origin);
        var upcoming=new ArrayDeque<Search>();
        upcoming.add(new Search(start,0));
        int radius=Math.max(1,quanta/2);
        while(!upcoming.isEmpty()){
            var node=upcoming.removeFirst();int next=node.distance+1;
            for(var side:SIDES){
                var p=node.p.relative(side);
                if(!visited.add(p)||!pass(state(p)))continue;
                if(vertical(p))return next;
                if(next<radius)upcoming.addLast(new Search(p,next));
            }
        }
        return WALL;
    }
    private void step(BlockPos p,BlockState s){
        int dist=s.getValue(LiquidBlock.LEVEL);
        if(dist>0){
            int next=sourceDistance(p);
            if(next>=quanta){level.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());return;}
            if(next!=dist){
                dist=next;
                level.setBlockAndUpdate(p,s.setValue(LiquidBlock.LEVEL,dist));
                level.scheduleTick(p,liquid,liquid.getTickDelay(level));
            }
        }
        if(pour(p.relative(gravity),1))return;
        if(dist+1>=quanta||dist>0&&vertical(p))return;
        int loss=feeds(p)?1:dist+1;
        // A full reservoir generally has no unoccupied side. Avoid a route search there.
        boolean open=false;
        for(var side:SIDES)if(replace(state(p.relative(side)))){open=true;break;}
        if(!open)return;
        int lowest=WALL;
        var routes=new EnumMap<Direction,Integer>(Direction.class);
        for(var side:SIDES){
            var q=p.relative(side);if(!pass(state(q)))continue;
            int score=cost(p,q);
            if(score<lowest){lowest=score;routes.clear();}
            if(score==lowest)routes.put(side,score);
        }
        for(var side:routes.keySet())pour(p.relative(side),loss);
    }
}
