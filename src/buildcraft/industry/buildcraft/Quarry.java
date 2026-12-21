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

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/** BuildCraft quarry. Frame work, drill travel and breaking are separate metered tasks. */
public final class Quarry extends Powered {
    public enum Task {NONE,FRAME,MOVE,BREAK}
    public static final long MAX_POWER=512*MJ;
    private Area frame,mine;
    private final ArrayList<BlockPos> order=new ArrayList<>();
    private final Set<BlockPos> missing=new HashSet<>();
    private final NavigableSet<BlockPos> clear;
    private Sweep sweep;
    private long index,inspected,visit;
    private boolean complete,blocked,started;
    private int outlets=-1;
    public boolean outlet(Direction side){return outlets>=0&&(outlets&(1<<side.ordinal()))!=0;}
    @Override public void neighbor(Block changed){
        if(level instanceof ServerLevel w&&frame!=null)updateOutlets(w);
    }
    private void updateOutlets(ServerLevel w){
        int next=0;
        for(var d:Direction.values()){
            var p=worldPosition.relative(d);
            if(w.isLoaded(p)&&Transport.items(w,p,d.getOpposite())!=null)next|=1<<d.ordinal();
        }
        if(outlets!=next){outlets=next;sync();}
    }
    private long retryAt;
    private Task task=Task.NONE;
    private BlockPos target;
    private Vec3 drill,from;
    private long paid,cost,rate;
    private Vec3 oldDrill,colliderPos;
    private float oldPhase,phase;
    private long movedAt;
    private List<VoxelShape> collision=List.of();
    Quarry(BlockPos p,BlockState s){
        super(p,s,0,24000*MJ);
        clear=new TreeSet<>(Comparator.<BlockPos>comparingDouble(p::distSqr)
                .thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ));
    }
    @Override public boolean wrench(Player player,BlockHitResult hit){return false;}
    @Override public boolean providesItems(Direction side){return true;}
    @Override public Boolean hasWork(){return frame!=null&&!complete&&!blocked;}
    public Area frame(){return frame;}
    /** Potential work tickets, including the block itself when it sits outside the frame. */
    public List<ChunkPos> areaChunks(){
        if(frame==null)return List.of();
        var list=new ArrayList<ChunkPos>();
        for(int x=frame.min().getX()>>4;x<=frame.max().getX()>>4;x++)
            for(int z=frame.min().getZ()>>4;z<=frame.max().getZ()>>4;z++)list.add(new ChunkPos(x,z));
        var home=new ChunkPos(worldPosition.getX()>>4,worldPosition.getZ()>>4);
        if(!list.contains(home))list.add(home);
        return list;
    }
    public Area mine(){return mine;}
    public boolean complete(){return complete;}
    public boolean blocked(){return blocked;}
    public long position(){return index;}
    public long powerRate(){return rate;}
    public long paid(){return paid;}
    public long targetCost(){return cost;}
    public Task task(){return task;}
    public BlockPos target(){return target;}
    public int held(){return level instanceof ServerLevel w?QuarrySites.held(w,worldPosition):0;}
    public List<BlockPos> edges(){return Collections.unmodifiableList(order);}
    public Vec3 drill(){return drill;}
    public Vec3 drill(float partial){
        if(drill==null||oldDrill==null||level.getGameTime()!=movedAt)return drill;
        return oldDrill.lerp(drill,partial);
    }
    public float phase(float partial){return level.getGameTime()!=movedAt?phase:oldPhase+(phase-oldPhase)*partial;}
    public List<VoxelShape> collision(){
        if(drill==null||frame==null)return List.of();
        if(drill==colliderPos)return collision;
        var high=Vec3.atCenterOf(frame.max());var low=Vec3.atCenterOf(frame.min());
        double x=drill.x+.5,z=drill.z+.5,y=high.y;
        colliderPos=drill;
        return collision=List.of(Shapes.create(new AABB(x,y,low.z,x,y,high.z).inflate(.25)),
            Shapes.create(new AABB(low.x,y,z,high.x,y,z).inflate(.25)),
            Shapes.create(new AABB(x,drill.y,z,x,y,z).inflate(.25)));
    }
    @Override public Component status(){
        var line=super.status().copy();if(frame==null)return line;
        return line.append("  "+frame.dimensions()+"  "+(complete?"✓":blocked?"×":task)+"  "+String.format(Locale.ROOT,"%.2f MJ/t",rate/(double)MJ)
            +(target==null?"":"  "+target.toShortString()));
    }
    private static boolean fits(Area b,BlockPos p){
        if(b.width()<3||b.depth()<3||b.width()>257||b.depth()>257||b.contains(p))return false;
        int x=Math.clamp(p.getX(),b.min().getX(),b.max().getX());
        int z=Math.clamp(p.getZ(),b.min().getZ(),b.max().getZ());
        if(Math.abs(x-p.getX())+Math.abs(z-p.getZ())!=1)return false;
        return (x==b.min().getX()||x==b.max().getX())&&(z==b.min().getZ()||z==b.max().getZ())
            ||p.getY()==b.min().getY()||p.getY()==b.max().getY();
    }
    @Override public void placed(net.minecraft.world.entity.LivingEntity placer,ItemStack item){
        super.placed(placer,item);
        if(level instanceof ServerLevel w&&frame==null)initialize(w);
    }
    private void initialize(ServerLevel w){
        var p=worldPosition;var d=facing().getOpposite();
        if(d.getAxis().isVertical())d=Direction.EAST;
        var behind=p.relative(d);
        Area chosen=null;BlockPos take=null;
        if(w.getBlockEntity(behind) instanceof Marker marker&&!marker.path){
            var bounds=marker.bounds();
            if(bounds.width()>=4&&bounds.depth()>=4&&fits(bounds,p)){chosen=bounds;take=behind;}
        }
        var survey=Survey.get(w);
        if(chosen==null)for(var c:survey.connections()){
            var b=c.box();
            if(c.path()||b.min().getY()!=p.getY()||!b.contains(behind)||!fits(b,p))continue;
            chosen=b;take=c.points().getFirst();break;
        }
        if(chosen==null)chosen=Area.of(behind.relative(d.getClockWise(),5),p.relative(d,11).relative(d.getCounterClockWise(),5).above(4));
        int height=Math.min(w.getHeight()-1,Math.max(chosen.height()-1,Settings.frameHeight.get()));
        int y=chosen.min().getY();
        if(y+height>w.getMaxY())y=Math.max(w.getMinY(),y-height);
        if(p.getY()!=y&&p.getY()!=y+height)y=Math.clamp(p.getY(),w.getMinY(),w.getMaxY()-height);
        var b=new Area(chosen.min().atY(y),chosen.max().atY(y+height));
        if(!w.isInWorldBounds(b.min())||!w.isInWorldBounds(b.max())||!w.getWorldBorder().isWithinBounds(b.min())||
            !w.getWorldBorder().isWithinBounds(b.max())||!fits(b,p)){blocked=true;return;}
        if(take!=null)survey.collect(w,take);
        frame=b;
        int low=Math.max(w.getMinY(),b.max().getY()-1-Settings.depth.get());
        mine=new Area(b.min().offset(1,0,1).atY(low),b.max().offset(-1,-1,-1));
        prepare();changed();sync();
    }
    private void prepare(){
        Gantry.index(this,true);sweep=new Sweep(mine,worldPosition);
        inspected=visit=0;clear.clear();missing.clear();order.clear();
        // Breadth-first frame order, shuffling within each shell as in the original.
        var seen=new HashSet<BlockPos>();var frontier=new ArrayList<BlockPos>();frontier.add(worldPosition);
        var steps=Arrays.asList(Direction.values());
        while(!frontier.isEmpty()){
            var next=new ArrayList<BlockPos>();
            for(var p:frontier){
                Collections.shuffle(steps);
                for(var d:steps){
                    var q=p.relative(d);if(!frame.edge(q)||!seen.add(q))continue;
                    next.add(q);order.add(q);
                }
            }
            Collections.shuffle(next);frontier=next;
        }
    }
    @Override public void onLoad(){
        super.onLoad();
        if(frame!=null){
            if(level instanceof ServerLevel&&mine!=null)prepare();else Gantry.index(this,true);
        }
    }
    @Override public void setRemoved(){Gantry.index(this,false);super.setRemoved();}
    @Override public void onChunkUnloaded(){Gantry.index(this,false);super.onChunkUnloaded();}
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState s){
        Gantry.index(this,false);
        if(level instanceof ServerLevel w){
            if(task==Task.BREAK&&target!=null)w.destroyBlockProgress(worldPosition.hashCode(),target,-1);
            if(started)for(var edge:order)if(w.getBlockState(edge).is(block("frame")))w.removeBlock(edge,false);
            QuarrySites.close(w,worldPosition);
        }
        super.preRemoveSideEffects(pos,s);
    }
    private boolean free(BlockState s){
        if(s.isAir())return true;
        if(!(s.getBlock() instanceof LiquidBlock))return false;
        var fluid=s.getFluidState().getType();if(fluid==Fluids.LAVA)return false;
        var spec=FluidCatalog.spec(BuiltInRegistries.FLUID.getKey(fluid).toString());
        return spec==null||spec.viscosity()<=1000;
    }
    private static boolean obstacle(BlockState s){return !s.isAir()&&!(s.getBlock() instanceof LiquidBlock);}
    private void check(ServerLevel w,BlockPos p){
        var s=w.getBlockState(p);boolean edge=frame.edge(p);
        boolean replace=edge&&!s.is(block("frame"));
        if(replace&&!obstacle(s))missing.add(p.immutable());else missing.remove(p);
        if((!edge||replace)&&obstacle(s))clear.add(p.immutable());else clear.remove(p);
        if(!clear.isEmpty()||!missing.isEmpty())complete=false;
    }
    private boolean descend(ServerLevel w,BlockPos p){
        var other=p.mutable();
        for(int y=mine.max().getY();y>p.getY();y--){
            other.setY(y);if(!free(w.getBlockState(other)))return false;
        }
        return true;
    }
    void notice(ServerLevel w,BlockPos p){
        if(frame==null||mine==null)return;
        if(frame.contains(p)){check(w,p);retryAt=0;return;}
        if(!mine.contains(p))return;
        if(target!=null&&target.equals(p)&&task==Task.BREAK)return;
        long at=sweep.index(p);
        if(at>=index)return;
        // A dropped gravel column or a block placed back into a cleared layer must be visited again.
        if(descend(w,p)){index=at;complete=false;blocked=false;retryAt=0;changed();}
    }
    private void inspect(ServerLevel w){
        long n=frame.volume();
        for(int i=0;i<(inspected>=n?10:500);i++){
            check(w,frame.at(visit));if(++visit==n)visit=0;
            if(inspected<n)inspected++;
        }
    }
    private void begin(Task type,BlockPos p,long amount){
        task=type;target=p;paid=0;cost=Math.max(1,amount);
        from=type==Task.MOVE?drill:null;
        changed();
    }
    private boolean pick(ServerLevel w){
        blocked=false;
        while(!clear.isEmpty()){
            var p=clear.first();check(w,p);
            if(!clear.contains(p))continue;
            if(!Works.canMine(w,p)){blocked=true;retryAt=w.getGameTime()+20;return false;}
            drill=null;begin(Task.BREAK,p,Works.cost(w,p));return true;
        }
        if(!missing.isEmpty()){
            for(var p:order){
                if(!missing.contains(p))continue;
                check(w,p);if(!missing.contains(p))continue;
                drill=null;begin(Task.FRAME,p,24*MJ);return true;
            }
        }
        if(drill==null){
            index=0;
            int x=Math.clamp(worldPosition.getX(),mine.min().getX(),mine.max().getX());
            int y=Math.clamp(worldPosition.getY(),mine.min().getY(),mine.max().getY());
            int z=Math.clamp(worldPosition.getZ(),mine.min().getZ(),mine.max().getZ());
            drill=new Vec3(x,y,z);
        }
        long end=Math.min(mine.volume(),index+4096);
        for(;index<end;index++){
            var p=sweep.at(index);
            var state=w.getBlockState(p);
            if(free(state)||state.getBlock() instanceof LiquidBlock||state.getDestroySpeed(w,p)<0||!descend(w,p)||!Works.canMine(w,p))continue;
            double distance=drill.distanceTo(Vec3.atLowerCornerOf(p));
            if(distance>=1)begin(Task.MOVE,p,(long)(distance*20*MJ));
            else begin(Task.BREAK,p,Works.cost(w,p));
            return true;
        }
        if(index==mine.volume()){
            complete=true;
            if(mine.width()==63&&mine.depth()==63||frame.width()==64&&frame.depth()==64)Milestones.grant(this,"diggy_diggy_hole");
        }
        changed();return false;
    }
    private void cancel(ServerLevel w,boolean refund){
        if(refund)micro=Math.min(limit,micro+paid);
        if(task==Task.BREAK)w.destroyBlockProgress(worldPosition.hashCode(),target,-1);
        task=Task.NONE;paid=cost=0;target=null;from=null;changed();
    }
    private boolean advance(ServerLevel w,long added){
        paid+=added;
        if(task==Task.MOVE){
            var end=Vec3.atLowerCornerOf(target);
            drill=paid>=cost?end:from.lerp(end,(double)paid/cost);
            if(paid<cost)return false;
            cancel(w,false);return true;
        }
        var state=w.getBlockState(target);
        if(task==Task.FRAME){
            if(obstacle(state)){check(w,target);cancel(w,true);return true;}
            if(paid<cost)return false;
            var frameBlock=(Framework.Frame)block("frame");
            boolean success=w.mayInteract(FakePlayerFactory.getMinecraft(w),target)
                &&w.setBlockAndUpdate(target,frameBlock.construct(w,target));
            if(success)started=true;
            else{blocked=true;retryAt=w.getGameTime()+20;}
            check(w,target);cancel(w,!success);return success;
        }
        if(free(state)||state.getBlock() instanceof LiquidBlock||state.getDestroySpeed(w,target)<0||
            drill!=null&&!descend(w,target)){cancel(w,true);return true;}
        if(paid<cost){
            if(added>0)w.destroyBlockProgress(worldPosition.hashCode(),target,(int)(paid*9/cost));
            return false;
        }
        var drops=Works.harvest(w,target,true);
        if(drops==null){blocked=true;retryAt=w.getGameTime()+20;cancel(w,true);return false;}
        if(drill!=null){
            for(var stack:drops)Works.give(w,worldPosition,stack,null);
            if(sweep.index(target)==index&&free(w.getBlockState(target)))index++;
        }else check(w,target);
        cancel(w,false);return true;
    }
    private long maxPower(){
        if(micro>=limit/2)return MAX_POWER;
        return Math.min(MAX_POWER,(micro+MJ/2)*512/12000);
    }
    private boolean operate(ServerLevel w){
        long budget=maxPower();int tasks=Math.max(1,(int)(budget*Settings.quarryTasks.get()/MAX_POWER));
        int divisor=Settings.quarryDivisor.get();
        double breaks=Settings.quarryRate.get(),speed=Settings.quarrySpeed.get();
        double blocks=breaks<.1?Double.POSITIVE_INFINITY:breaks/20;
        double travel=speed<.1?Double.POSITIVE_INFINITY:speed/20;
        for(int i=0;i<tasks;i++){
            if(task!=Task.NONE){
                if(task==Task.BREAK)cost=Math.max(1,Works.cost(w,target));
                long need=Math.max(0,cost-paid);
                if(task==Task.MOVE)need=Math.min(need,(long)(Math.max(0,travel)*20*MJ));
                if(task==Task.BREAK)need=Math.min(need,(long)(Math.max(0,blocks)*cost));
                int den=divisor==0?1:divisor,num=divisor==0?1:divisor+i;
                long requested=need>Long.MAX_VALUE/num?Long.MAX_VALUE:need*num/den;
                long spend=Math.min(micro,Math.min(budget,requested));
                long credit=Math.min(need,(spend*den+(need%den*num%den==0?0:num-1))/num);
                micro-=spend;budget-=spend;rate+=spend;
                if(task==Task.BREAK)blocks-=(double)credit/cost;
                if(task==Task.MOVE)travel-=(double)credit/(20*MJ);
                if(!advance(w,credit))break;
            }
            if(!pick(w))break;
        }
        return rate>0;
    }
    @Override protected boolean work(ServerLevel w){
        rate=0;
        if(frame==null){
            if(!blocked)initialize(w);
            if(frame==null)return false;
        }
        if(outlets<0||((w.getGameTime()+worldPosition.hashCode())&63)==0)updateOutlets(w);
        boolean request=micro>0&&!complete&&!blocked;
        if(w.getGameTime()<retryAt)return false;
        if(!QuarrySites.ready(w,worldPosition,frame,request)){
            if(request&&!blocked)active(w);
            return false;
        }
        inspect(w);
        if(inspected<frame.volume()){
            if(request)active(w);
            return false;
        }
        if(complete||blocked&&micro==0)return false;
        var prev=drill;var previousTask=task;var previousTarget=target;long beforePaid=paid;
        boolean did=operate(w);
        if(rate>=MAX_POWER)Milestones.fullPower(this,w);
        if(did||!complete&&task==Task.NONE&&micro>0&&!blocked)active(w);
        if(prev!=drill||task!=previousTask||target!=previousTarget||beforePaid!=paid)sync();
        return did;
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);if(frame==null)return;
        out.store("Frame",Area.CODEC,frame);out.store("Mine",Area.CODEC,mine);
        out.putLong("Index",index);out.putBoolean("Started",started);out.putBoolean("Done",complete);
        if(drill!=null)out.store("Drill",Vec3.CODEC,drill);
        if(task!=Task.NONE){
            out.putInt("Task",task.ordinal());out.store("Target",BlockPos.CODEC,target);
            if(from!=null)out.store("Start",Vec3.CODEC,from);
            out.putLong("Paid",paid);out.putLong("Cost",cost);
        }
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        var b=in.read("Frame",Area.CODEC).orElse(null);var m=in.read("Mine",Area.CODEC).orElse(null);
        if(b==null||m==null||!fits(b,worldPosition)||!b.min().offset(1,0,1).atY(m.min().getY()).equals(m.min())||
           !b.max().offset(-1,-1,-1).equals(m.max())||b.height()>4096||m.height()>4097)return;
        frame=b;mine=m;started=in.getBooleanOr("Started",false);complete=in.getBooleanOr("Done",false);
        index=Math.clamp(in.getLongOr("Index",0),0L,m.volume());sweep=new Sweep(mine,worldPosition);
        drill=in.read("Drill",Vec3.CODEC).orElse(null);
        if(drill!=null&&!mine.contains(BlockPos.containing(drill)))drill=null;
        task=Task.values()[Math.clamp(in.getIntOr("Task",0),0,3)];
        target=in.read("Target",BlockPos.CODEC).orElse(null);
        from=in.read("Start",Vec3.CODEC).orElse(null);
        if(task==Task.NONE||target==null||task==Task.MOVE&&(from==null||!m.contains(BlockPos.containing(from)))||
            (task==Task.FRAME?!b.edge(target):drill==null?!b.contains(target):!m.contains(target))){
            task=Task.NONE;target=null;from=null;paid=cost=0;
        }else{
            cost=Math.max(1,in.getLongOr("Cost",1));
            paid=Math.clamp(in.getLongOr("Paid",0),0L,cost);
        }
    }
    @Override protected void writeDisplay(CompoundTag tag,HolderGetter.Provider registries){
        if(frame==null)return;
        tag.store("Frame",Area.CODEC,frame);tag.putInt("Outlets",outlets);
        if(drill!=null)tag.store("Drill",Vec3.CODEC,drill);
        if(target!=null&&task==Task.BREAK&&paid>0){
            tag.store("Breaking",BlockPos.CODEC,target);tag.putFloat("Phase",(float)paid/cost);
        }
    }
    @Override public void handleUpdateTag(ValueInput in){
        var b=in.read("Frame",Area.CODEC).orElse(null);
        if(!Objects.equals(b,frame)){
            Gantry.index(this,false);frame=b;
            if(frame!=null&&fits(frame,worldPosition))Gantry.index(this,true);else frame=null;
        }
        outlets=in.getIntOr("Outlets",0);oldDrill=drill;oldPhase=phase;
        drill=in.read("Drill",Vec3.CODEC).orElse(null);
        target=in.read("Breaking",BlockPos.CODEC).orElse(null);
        phase=in.getFloatOr("Phase",0);movedAt=level!=null?level.getGameTime():0;
    }
}