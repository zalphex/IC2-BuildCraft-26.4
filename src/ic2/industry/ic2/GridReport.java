package industry.ic2;


import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/** Read-only graph built for the command, including idle networks and insulated/painted wires. */
final class GridReport {
    record Group(String level,BlockPos low,BlockPos high,int count,int branches){}
    private record Vertex(BlockState state,int in,int out){
        boolean links(Vertex other,Direction d){
            int a=1<<d.ordinal(),b=1<<d.getOpposite().ordinal();
            return ((in&a)!=0&&(other.out&b)!=0||(out&a)!=0&&(other.in&b)!=0)&&Conduit.compatible(state,other.state);
        }
    }
    private static final Direction[] SIDES=Direction.values();
    static List<Group> read(MinecraftServer server){
        List<Group> report=new ArrayList<>();
        for(var w:server.getAllLevels())level(w,report);
        report.sort(Comparator.comparingInt(Group::branches).thenComparingInt(Group::count).reversed());
        return report;
    }
    private static boolean wire(BlockState s){
        var b=s.getBlock();
        return b instanceof Conduit||b instanceof Foam.Covered;
    }
    private static void level(ServerLevel w,List<Group> out){
        var graph=new HashMap<BlockPos,Vertex>();
        w.getChunkSource().chunkMap.forEachBlockTickingChunk(c->{
            c.findBlocks(GridReport::wire,(p,s)->{
                var node=Foam.Covered.wire(s);
                if(node.getBlock() instanceof Conduit line&&line.conducting(node))graph.put(p.immutable(),new Vertex(node,63,63));
            });
            for(var be:c.getBlockEntities().values())if(be instanceof IndustrialMachine m&&!m.isRemoved()){
                int in=0,power=0;
                for(var d:SIDES){
                    if(m.accepts(d))in|=1<<d.ordinal();
                    if(m.sends(d))power|=1<<d.ordinal();
                }
                if(in!=0||power!=0)graph.put(m.getBlockPos(),new Vertex(m.getBlockState(),in,power));
            }
        });
        var seen=new HashSet<BlockPos>();var queue=new ArrayDeque<BlockPos>();
        for(var start:graph.keySet()){
            if(!seen.add(start))continue;
            int n=0,complex=0;var low=start;var high=start;
            queue.addLast(start);
            while(!queue.isEmpty()){
                var p=queue.removeFirst();var v=graph.get(p);n++;int links=0;
                low=new BlockPos(Math.min(low.getX(),p.getX()),Math.min(low.getY(),p.getY()),Math.min(low.getZ(),p.getZ()));
                high=new BlockPos(Math.max(high.getX(),p.getX()),Math.max(high.getY(),p.getY()),Math.max(high.getZ(),p.getZ()));
                for(var d:SIDES){
                    var next=p.relative(d);var vertex=graph.get(next);
                    if(vertex!=null&&v.links(vertex,d)){links++;if(seen.add(next))queue.addLast(next);}
                }
                if(links>2)complex++;
            }
            out.add(new Group(w.dimension().identifier().toString(),low,high,n,complex));
        }
    }
    private GridReport(){}
}
