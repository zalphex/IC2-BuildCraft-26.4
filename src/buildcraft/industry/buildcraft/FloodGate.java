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

import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/** The frontier shares parent links instead of allocating a copy of the complete path for each position. */
public final class FloodGate extends Station {
    private static final Direction[] DOWN={Direction.DOWN,Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST};
    private static final Direction[] UP={Direction.UP,Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST};
    private final Deque<BlockPos> queue=new ArrayDeque<>();
    private final Map<BlockPos,BlockPos> parent=new HashMap<>();
    private String previous="";
    private int delay;
    FloodGate(BlockPos p,BlockState s){super(p,s,0);addTank("tank",2000,true,true,f->true);}
    public boolean opened(Direction side){return side!=Direction.UP&&getBlockState().getValue(StationBlock.SIDES.get(side));}
    public void toggle(Direction side){
        if(side==Direction.UP)return;
        level.setBlockAndUpdate(worldPosition,getBlockState().cycle(StationBlock.SIDES.get(side)));
        queue.clear();parent.clear();delay=0;changed();
    }
    @Override public boolean wrench(Player player,BlockHitResult hit){toggle(hit.getDirection());return true;}
    private boolean matches(ServerLevel w,BlockPos p,Fluid f){
        return w.isLoaded(p)&&w.getFluidState(p).is(f);
    }
    private boolean fillable(ServerLevel w,BlockPos p,Fluid f){
        var s=w.getBlockState(p);
        return s.isAir()||s.getBlock() instanceof LiquidBlock&&s.getFluidState().is(f)&&!s.getFluidState().isSource();
    }
    private void scan(ServerLevel w,Fluid f){
        queue.clear();parent.clear();
        var pending=new ArrayDeque<BlockPos>();
        parent.put(worldPosition,worldPosition);
        for(var dir:DOWN)if(opened(dir)){
            var q=worldPosition.relative(dir);
            parent.put(q,worldPosition);pending.addLast(q);
        }
        var directions=Tank.gaseous(tank(0).fluid())?UP:DOWN;
        while(!pending.isEmpty()&&queue.size()<4096){
            var p=pending.removeFirst();
            if(p.distSqr(worldPosition)>4096||!w.isLoaded(p)||w.isOutsideBuildHeight(p)||!w.getWorldBorder().isWithinBounds(p))continue;
            if(fillable(w,p,f))queue.addLast(p);else if(!matches(w,p,f))continue;
            for(var side:directions){
                var q=p.relative(side);if(parent.putIfAbsent(q,p)==null)pending.addLast(q);
            }
        }
    }
    private boolean place(ServerLevel world,Fluid f){
        var dest=queue.removeFirst();
        if(!world.isLoaded(dest)||!fillable(world,dest,f))return false;
        for(var p=parent.get(dest);p!=null&&!p.equals(worldPosition);p=parent.get(p))
            if(!matches(world,p,f))return false;
        var worker=FakePlayerFactory.getMinecraft(world);
        if(!world.mayInteract(worker,dest)||!FluidUtil.tryPlaceFluid(Transport.fluid(tank(0).fluid()),worker,world,dest,true))return false;
        tank(0).drain(1000,true);Milestones.grant(this,"flooding_the_world");
        delay=cursor=0;
        for(var side:Mining.SIDES)world.updateNeighborsAt(dest.relative(side),getBlockState().getBlock());
        active(world);return true;
    }
    @Override protected boolean work(ServerLevel w){
        if(tank(0).amount()<1000)return false;
        var name=tank(0).fluid();
        if(!previous.equals(name)){previous=name;queue.clear();parent.clear();delay=cursor=0;}
        var resource=Transport.fluid(name);
        if(resource.isEmpty())return false;
        Fluid f=resource.getFluid();cursor++;
        if(cursor%16==0&&!queue.isEmpty()){
            if(place(w,f))return true;
            scan(w,f);
        }
        if(queue.isEmpty()&&cursor>=(16<<delay)){
            delay=Math.min(4,delay+1);cursor=0;scan(w,f);
        }
        if(!queue.isEmpty())active(w);
        return !queue.isEmpty();
    }
}
