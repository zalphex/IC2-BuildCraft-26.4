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

import it.unimi.dsi.fastutil.longs.*;
import net.minecraft.world.level.material.*;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.minecraft.core.registries.BuiltInRegistries;

/** Common tube drive with a vertical mining head or a connected-fluid search. */
public final class Bore extends Powered {
    private static final Direction[] LIQUID={Direction.UP,Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST};
    private static final Direction[] GAS={Direction.DOWN,Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST};
    private final boolean pump;
    @Override public boolean providesItems(Direction side){return !pump&&side!=Direction.DOWN;}
    private BlockPos target,inlet;
    private long paid,cost,lastScan=-1000,springCheck;
    private int length;
    private boolean complete,check=true,infinite;
    private String liquid="";
    private Fluid fluid=Fluids.EMPTY;
    private Search search;
    private BlockPos spring;
    private static final class Search {
        final LongOpenHashSet checked=new LongOpenHashSet();
        final Long2LongOpenHashMap parent=new Long2LongOpenHashMap();
        final LongArrayFIFOQueue frontier=new LongArrayFIFOQueue(),sources=new LongArrayFIFOQueue();
        final Direction[] steps;
        final boolean water;
        Search(String id){steps=Tank.gaseous(id)?GAS:LIQUID;water=id.equals("minecraft:water")&&!Settings.consumeWater.get();}
    }
    Bore(BlockPos pos,BlockState s){
        super(pos,s,0,(Content.id(s).equals("pump")?50:500)*MJ);
        pump=id.equals("pump");
        if(pump)addTank("tank",16000,false,true,f->true);
    }
    public boolean isPump(){return pump;}
    public boolean complete(){return complete;}
    public int length(){return length;}
    private double shown=-1,previous;
    public void clientTick(){
        if(shown<0)shown=length;
        previous=shown;
        shown=Math.abs(length-shown)<.01?length:shown+(length-shown)/7;
    }
    public double extension(float t){return shown<0?length:previous+(shown-previous)*t;}
    public BlockPos target(){return target;}
    public boolean infinite(){return infinite;}
    public long paid(){return paid;}
    @Override public boolean fromRedstone(){return pump;}
    @Override public void neighbor(Block b){if(b!=block("mining_tube"))check=true;}
    private void tubes(ServerLevel w,int n){
        if(length==n)return;
        var tube=block("mining_tube");
        for(int i=1;i<Math.max(n,length);i++){
            var p=worldPosition.below(i);var s=w.getBlockState(p);
            if(i>=n){if(s.is(tube))w.removeBlock(p,false);}
            else if(s.isAir())w.setBlockAndUpdate(p,tube.defaultBlockState());
            else if(!s.is(tube))break;
        }
        length=n;changed();sync();
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState s){
        if(level instanceof ServerLevel w){
            if(target!=null)w.destroyBlockProgress(worldPosition.hashCode(),target,-1);
            tubes(w,0);
        }
        super.preRemoveSideEffects(pos,s);
    }
    private int depth(ServerLevel w){return Math.min(Settings.depth.get(),worldPosition.getY()-w.getMinY());}
    private static boolean breakable(ServerLevel w,BlockPos p){
        if(!Works.canMine(w,p))return false;
        var fluid=w.getFluidState(p);
        if(fluid.isEmpty())return true;
        var type=fluid.getType();
        if(type==Fluids.LAVA)return false;
        var spec=FluidCatalog.spec(BuiltInRegistries.FLUID.getKey(type).toString());
        return spec==null||spec.viscosity()<=1000;
    }
    private void findBlock(ServerLevel w){
        var old=target;
        target=null;int length=0;
        var tube=block("mining_tube");
        for(int i=1,max=depth(w);i<=max;i++){
            BlockPos p=worldPosition.below(i);
            var s=w.getBlockState(p);
            if(s.isAir()||s.is(tube))continue;
            if(breakable(w,p)){target=p;length=i;}
            break;
        }
        if(!Objects.equals(old,target)&&old!=null)w.destroyBlockProgress(worldPosition.hashCode(),old,-1);
        complete=target==null;lastScan=w.getGameTime();tubes(w,length);check=false;
    }
    private boolean mine(ServerLevel w){
        if(target==null||!breakable(w,target)){
            if(check||target!=null||w.getGameTime()-lastScan>=256)findBlock(w);
            return false;
        }
        cost=Works.cost(w,target);
        long amount=Math.clamp(micro,0L,Math.max(0,cost-paid));
        if(amount<=0&&paid<cost)return false;
        micro-=amount;paid+=amount;
        if(paid>=cost){
            paid=0;
            w.destroyBlockProgress(worldPosition.hashCode(),target,-1);
            var drops=Works.harvest(w,target,false);
            if(drops==null){target=null;complete=true;lastScan=w.getGameTime();return false;}
            for(var stack:drops)Works.give(w,worldPosition,stack,null);
            findBlock(w);
        }else w.destroyBlockProgress(worldPosition.hashCode(),target,(int)(paid*9/cost));
        return true;
    }
    private boolean same(ServerLevel w,BlockPos p){
        return w.isLoaded(p)&&w.getBlockState(p).getBlock() instanceof LiquidBlock&&w.getFluidState(p).is(fluid);
    }
    private void scan(ServerLevel w){
        target=inlet=null;search=null;infinite=false;liquid="";fluid=Fluids.EMPTY;
        lastScan=w.getGameTime();check=false;
        for(int i=1,max=depth(w);i<=max;i++){
            var p=worldPosition.below(i);
            var state=w.getBlockState(p);
            if(state.getBlock() instanceof LiquidBlock&&!state.getFluidState().isEmpty()){
                inlet=p;fluid=state.getFluidState().getType();
                liquid=BuiltInRegistries.FLUID.getKey(fluid).toString();break;
            }
            if(!state.isAir()&&!state.is(block("mining_tube")))break;
        }
        if(inlet==null||!tank(0).accepts(liquid)){complete=true;tubes(w,0);return;}
        if(liquid.equals("buildcraft:oil"))locateSpring(w);
        search=new Search(liquid);long start=inlet.asLong();
        search.parent.put(start,start);search.frontier.enqueue(start);search.checked.add(start);
        if(w.getFluidState(inlet).isSource())search.sources.enqueue(start);
        complete=false;
    }
    private void locateSpring(ServerLevel w){
        if(w.getGameTime()<springCheck)return;
        if(spring==null||!w.isLoaded(spring)||!(w.getBlockEntity(spring) instanceof OilSpring))spring=OilSpring.nearest(w,worldPosition);
        springCheck=w.getGameTime()+(spring==null?100:600);
    }
    private boolean remote(ServerLevel w,BlockPos p){
        return Settings.loading.get()!=Settings.Load.NONE&&ActiveChunks.enabled()&&w.isInWorldBounds(p)&&w.getWorldBorder().isWithinBounds(p);
    }
    private boolean renewable(ServerLevel w,BlockPos p){
        if(!w.isLoaded(p)||!w.getFluidState(p).isSourceOfType(Fluids.WATER))return false;
        var under=w.getBlockState(p.below());
        if(!under.isSolid()&&!under.getFluidState().isSourceOfType(Fluids.WATER))return false;
        int adjacent=0;
        for(var dir:Direction.Plane.HORIZONTAL){
            var other=p.relative(dir);
            if(search.parent.containsKey(other.asLong())&&w.isLoaded(other)&&w.getFluidState(other).isSourceOfType(Fluids.WATER)
                    &&++adjacent==2)return true;
        }
        return false;
    }
    private void search(ServerLevel w){
        int radius=Settings.pumpDistance.get(),sq=radius*radius;
        var s=search;
        // Bound per-tick CPU in very large bodies of fluid. Search results are still consumed farthest first.
        for(int i=0;i<4096&&!s.frontier.isEmpty();i++){
            long key=s.frontier.firstLong();var p=BlockPos.of(key);
            for(var side:s.steps){
                var q=p.relative(side);long n=q.asLong();
                if(q.distSqr(inlet)>sq)continue;
                if(s.checked.contains(n))continue;
                // Keep the head of the queue intact until the adjoining chunk is ready.
                if(!w.isLoaded(q)&&remote(w,q)&&((micro==0&&paid<10*MJ)||!reach(w,q)))return;
                s.checked.add(n);
                if(!same(w,q))continue;
                boolean source=w.getFluidState(q).isSource();
                s.parent.put(n,key);s.frontier.enqueue(n);
                if(source)s.sources.enqueue(n);
            }
            s.frontier.dequeueLong();
            if(s.water&&renewable(w,p)){
                infinite=true;s.frontier.clear();s.sources.clear();s.sources.enqueue(key);
            }
        }
        if(s.frontier.isEmpty()){
            s.checked.clear();s.checked.trim();nextSource(w);
        }
    }
    private void nextSource(ServerLevel w){
        target=null;
        while(!search.sources.isEmpty()){
            var p=BlockPos.of(search.sources.dequeueLastLong());
            if(!w.isLoaded(p)&&remote(w,p)||same(w,p)&&w.getFluidState(p).isSource()){target=p;break;}
        }
        complete=target==null;
        if(complete){search=null;releaseWorkArea();}
        tubes(w,complete?0:worldPosition.getY()-inlet.getY());
        changed();
    }
    private enum Route { WAIT, BLOCKED, OPEN }
    private Route connected(ServerLevel w){
        for(long n=target.asLong();;){
            var point=BlockPos.of(n);
            if(!search.parent.containsKey(n))return Route.BLOCKED;
            if(!w.isLoaded(point)&&remote(w,point)&&!reach(w,point))return Route.WAIT;
            if(!same(w,point))return Route.BLOCKED;
            long parent=search.parent.get(n);
            if(n==parent)return Route.OPEN;
            n=parent;
        }
    }
    private boolean pump(ServerLevel w){
        var t=tank(0);cost=10*MJ;
        if(t.amount()>8000)return false;
        if(search==null){
            if(!check&&w.getGameTime()-lastScan<30)return false;
            scan(w);
        }
        if(search==null)return false;
        if(!search.frontier.isEmpty()){
            search(w);return search!=null&&micro>0;
        }
        if(target==null)return false;
        long amount=Math.clamp(micro,0L,Math.max(0,cost-paid));paid+=amount;micro-=amount;
        if(paid<cost)return amount>0;
        var route=connected(w);
        if(route==Route.WAIT)return false;
        if(route==Route.BLOCKED||!w.getFluidState(target).isSource()||t.fill(liquid,1000,false)!=1000||
                !w.mayInteract(FakePlayerFactory.getMinecraft(w),target)){
            search=null;target=null;infinite=false;releaseWorkArea();return false;
        }
        // The player can dismantle the pool while the queue is waiting for MJ.
        // Only a source that is still renewable may be pumped without consuming it.
        if(infinite&&!renewable(w,target))infinite=false;
        if(!infinite){
            if(!w.setBlockAndUpdate(target,Blocks.AIR.defaultBlockState()))return false;
            search.parent.remove(target.asLong());
        }
        t.fill(liquid,1000,true);paid=0;
        Milestones.grant(this,"draining_the_world");
        if(liquid.equals("buildcraft:oil")){
            Milestones.grant(this,"oil_platform");
            locateSpring(w);
            if(spring!=null&&w.isLoaded(spring)&&w.getBlockEntity(spring) instanceof OilSpring node)node.take(this,target);
        }
        if(!infinite)nextSource(w);
        return true;
    }
    @Override protected boolean work(ServerLevel w){
        boolean did=pump?pump(w):mine(w);
        if(pump){
            for(var d:Mining.SIDES){
                if(tank(0).amount()==0)break;
                if(autoOutput(0,d,tank(0).amount())>0)did=true;
            }
        }
        if(did)active(w);
        progress=(int)Math.min(Integer.MAX_VALUE,paid/1000);duration=(int)Math.min(Integer.MAX_VALUE,cost/1000);
        if(w.getGameTime()%10==Math.floorMod(worldPosition.hashCode(),10)&&(did||running()||fluidChanged(w,1)))sync();
        return did;
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        spring=in.read("Spring",BlockPos.CODEC).orElse(null);
        paid=Math.max(0,in.getLongOr("Paid",0));cost=Math.max(0,in.getLongOr("Cost",0));
        length=Math.clamp(in.getIntOr("Length",0),0,4096);complete=in.getBooleanOr("Complete",false);
        if(!pump&&length>0)target=worldPosition.below(length);
        check=true;
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);if(spring!=null)out.store("Spring",BlockPos.CODEC,spring);out.putLong("Paid",paid);out.putLong("Cost",cost);
        out.putInt("Length",length);out.putBoolean("Complete",complete);
    }
    @Override protected void writeDisplay(CompoundTag tag,HolderGetter.Provider reg){
        super.writeDisplay(tag,reg);tag.putLong("Stored",micro);tag.putInt("Length",length);tag.putBoolean("Complete",complete);
    }
    @Override public void handleUpdateTag(ValueInput in){
        super.handleUpdateTag(in);micro=in.getLongOr("Stored",0);length=in.getIntOr("Length",0);complete=in.getBooleanOr("Complete",false);
    }
}
