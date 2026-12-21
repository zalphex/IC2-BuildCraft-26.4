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

import com.mojang.authlib.GameProfile;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static industry.ic2.Readings.*;

/** The template and blueprint builders share the 16+16 task queues in SnapshotBuilder.
 * Ten positions are checked per tick. Ordering is maintained incrementally without sorting a full box each tick. */
public abstract class Construction extends Powered {
    protected static final GameProfile PROFILE=new GameProfile(UUID.fromString("c1ed100d-08e9-4c45-87eb-8abe942cf3b6"),"[Builder]");
    private static final int BREAK=2,PLACE=3,MAX=16;
    private static final long RATE=256*MJ;
    private static final Map<ServerLevel,Set<Construction>> activeSites=new java.util.concurrent.ConcurrentHashMap<>();
    protected Area site;
    protected boolean excavate=true,complete;
    protected final int resources;
    private int scan;
    private boolean checked;
    private final Map<BlockPos,Job> cutting=new LinkedHashMap<>(),building=new LinkedHashMap<>();
    private final Set<BlockPos> demolition,assembly;
    private final Set<BlockPos> fluids=new HashSet<>();
    private long clientAt;
    private int queueId;
    private boolean full=true,moving;
    private Vec3 robot,oldRobot;
    private boolean visual;
    private BlockPos center=BlockPos.ZERO;
    private Stock blocked;
    public record Bundle(List<ItemStack> items,String fluid,int amount){
        public static final Bundle EMPTY=new Bundle(List.of(),"",0);
        Bundle(ItemStack stack){this(List.of(stack),"",0);}
        public ItemStack display(){
            if(!items.isEmpty())return items.getFirst();
            return amount==0?ItemStack.EMPTY:Stacks.vessel(new ItemStack(Items.BUCKET),fluid);
        }
    }
    public static final class Job {
        public final BlockPos pos;
        public final Bundle cargo;
        private long paid,cost,prev;
        Job(BlockPos p,Bundle cargo,long cost){this.pos=p.immutable();this.cargo=cargo;this.cost=Math.max(1,cost);}
        public long paid(){return paid;}
        public long cost(){return cost;}
        public double fraction(double partial){return Math.clamp((prev+(paid-prev)*partial)/cost,0,1);}
    }
    protected Construction(BlockPos p,BlockState s,int offset){
        super(p,s,offset+27,16000*MJ);
        resources=offset;
        demolition=new TreeSet<>(order(true));
        assembly=new TreeSet<>(order(false));
    }
    public Area site(){return site;}
    public int leftToBreak(){return excavate?demolition.size():0;}
    public int leftToPlace(){return assembly.size();}
    public boolean excavate(){return excavate;}
    public boolean done(){return complete;}
    public Collection<Job> building(){return Collections.unmodifiableCollection(building.values());}
    public Collection<Job> cutting(){return Collections.unmodifiableCollection(cutting.values());}
    public Vec3 robot(float partial){return robot==null||oldRobot==null||!live()?robot:oldRobot.lerp(robot,partial);}
    public boolean live(){return level!=null&&clientAt==level.getGameTime();}
    public Vec3 flight(Job job,float partial){
        double t=job.fraction(live()?partial:1);
        var delta=Vec3.atLowerCornerOf(job.pos.subtract(worldPosition));
        return delta.scale(t).add(.5,1+Math.sin(Math.PI*t)*(Math.abs(delta.y)+1),.5);
    }
    @Override public Boolean hasWork(){return site!=null&&enabled()&&!complete;}
    @Override public boolean wrench(Player player,BlockHitResult hit){return false;}
    @Override public boolean canPlaceItem(int slot,ItemStack stack){return slot>=resources&&slot<resources+27&&stack.getItem() instanceof BlockItem;}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack stack,Direction side){return false;}
    private Comparator<BlockPos> order(boolean remove){
        return Comparator.<BlockPos>comparingLong(p->{
            var ref=remove?center:worldPosition;
            long dx=p.getX()-ref.getX(),dz=p.getZ()-ref.getZ();
            long layer=100000L*Math.abs((long)p.getY()-worldPosition.getY());
            return remove?dx*dx+dz*dz-layer:layer-dx*dx-dz*dz;
        }).thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ);
    }
    static void unload(ServerLevel w){activeSites.remove(w);}
    static void notice(ServerLevel w,BlockPos p){
        var collection=activeSites.get(w);if(collection==null)return;
        for(var site:collection)if(!site.isRemoved()&&site.site!=null&&site.site.contains(p)){
            // Invalidate only the updated location. The hook can run during placement of a multiblock.
            if(site.enabled())site.inspect(w,p.immutable());
        }
    }
    private void index(boolean enabled){
        if(!(level instanceof ServerLevel w))return;
        if(enabled&&site!=null){activeSites.computeIfAbsent(w,l->new HashSet<>()).add(this);return;}
        var group=activeSites.get(w);
        if(group!=null){group.remove(this);if(group.isEmpty())activeSites.remove(w,group);}
    }
    @Override public void onLoad(){super.onLoad();index(true);}
    @Override public void setRemoved(){index(false);super.setRemoved();}
    @Override public void onChunkUnloaded(){index(false);super.onChunkUnloaded();}
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state){
        index(false);
        if(level instanceof ServerLevel w){
            for(var j:cutting.values())w.destroyBlockProgress(j.pos.hashCode(),j.pos,-1);
        }
        super.preRemoveSideEffects(pos,state);
    }
    @Override public void addDrops(List<ItemStack> out){
        super.addDrops(out);
        for(var job:building.values()){
            for(var s:job.cargo.items)out.add(s.copy());
            if(job.cargo.amount>0)Shard.add(out,job.cargo.fluid,job.cargo.amount);
        }
    }
    public static boolean valid(Area site){
        // Original Snapshot uses a signed 32-bit cell index. Reject coordinate overflow.
        return site!=null&&site.volume()>0&&site.volume()<=Integer.MAX_VALUE&&site.width()<=32768&&site.depth()<=32768&&site.height()<=4096;
    }
    protected void assign(Area area){
        releaseWorkArea();
        if(level instanceof ServerLevel w){
            index(false);
            for(var job:cutting.values())cancel(w,job);
            for(var job:building.values())cancel(w,job);
        }
        site=valid(area)?area:null;scan=0;checked=complete=false;blocked=null;
        assembly.clear();demolition.clear();fluids.clear();cutting.clear();building.clear();
        if(site!=null)center=BlockPos.containing(site.bounds().getCenter());
        index(true);changed();sync();
    }
    protected void cancel(ServerLevel w,Job job){
        micro+=Math.min(limit-micro,job.paid);changed();
        if(job.cargo==null){w.destroyBlockProgress(job.pos.hashCode(),job.pos,-1);return;}
        for(var s:job.cargo.items){
            if(!output(resources,27,List.of(s),true))Block.popResource(w,worldPosition,s.copy());
        }
        int remaining=job.cargo.amount;
        if(remaining>0){
            String id=job.cargo.fluid;
            for(var tank:tanks)if(remaining>0)remaining-=tank.fill(id,remaining,true);
            if(remaining>0){
                var drops=new ArrayList<ItemStack>();Shard.add(drops,id,remaining);
                for(var s:drops)Block.popResource(w,worldPosition,s);
            }
        }
        blocked=null;
    }
    protected abstract boolean enabled();
    protected abstract boolean wanted(BlockPos p);
    protected boolean correct(ServerLevel w,BlockPos p){return !w.isEmptyBlock(p);}
    protected boolean ready(ServerLevel w,BlockPos p){return w.isEmptyBlock(p);}
    protected boolean placeable(ServerLevel w,BlockPos p){return w.isEmptyBlock(p);}
    protected boolean before(ServerLevel w){return control()!=1;}
    protected boolean after(ServerLevel w,boolean done){return done;}
    protected boolean canSupply(BlockPos p){return true;}
    protected boolean available(){
        for(int i=resources;i<resources+27;i++)if(getItem(i).getItem() instanceof BlockItem)return true;
        return false;
    }
    protected Bundle reserve(ServerLevel w,BlockPos pos){
        for(int i=resources;i<resources+27;i++)if(getItem(i).getItem() instanceof BlockItem){
            var s=removeItem(i,1);if(!s.isEmpty())return new Bundle(s);
        }
        return null;
    }
    protected boolean place(ServerLevel w,Job job){
        if(job.cargo.items.isEmpty()||!w.isEmptyBlock(job.pos))return false;
        var fake=FakePlayerFactory.get(w,PROFILE);
        if(!w.mayInteract(fake,job.pos))return false;
        var inv=fake.getInventory();inv.clearContent();
        fake.snapTo(Vec3.atCenterOf(worldPosition),facing().getOpposite().toYRot(),0);
        var held=job.cargo.items.getFirst().copy();
        fake.setItemInHand(MAIN_HAND,held);
        try{
            var hit=new BlockHitResult(Vec3.atBottomCenterOf(job.pos),Direction.UP,job.pos,false);
            var result=held.useOn(new UseOnContext(fake,MAIN_HAND,hit));
            return result.consumesAction()&&!w.isEmptyBlock(job.pos);
        }finally{inv.clearContent();}
    }
    private int need(ServerLevel w,BlockPos p){
        if(p.equals(worldPosition)||!w.isInWorldBounds(p)||!w.getWorldBorder().isWithinBounds(p))return 1;
        if(!w.isLoaded(p))return 0;
        if(!wanted(p))return w.isEmptyBlock(p)?1:BREAK;
        if(correct(w,p))return 1;
        return placeable(w,p)?PLACE:BREAK;
    }
    protected void onDifference(BlockPos pos,boolean wasMissing,boolean nowMissing){}
    private void inspect(ServerLevel w,BlockPos p){
        int next=need(w,p);
        if(next==0)return;
        boolean old=assembly.contains(p)||demolition.contains(p)||fluids.contains(p);
        if(next==BREAK){
            if(w.getBlockState(p).getBlock() instanceof LiquidBlock){demolition.remove(p);fluids.add(p);}
            else{fluids.remove(p);demolition.add(p);}
        }else{demolition.remove(p);fluids.remove(p);}
        if(next==PLACE)assembly.add(p);else assembly.remove(p);
        if(old!=(next>1)){onDifference(p,old,next>1);blocked=null;}
        if(next==PLACE||next==BREAK&&excavate)complete=false;
    }
    protected boolean access(ServerLevel w,BlockPos p){
        if(!w.isInWorldBounds(p)||!w.getWorldBorder().isWithinBounds(p))return false;
        return micro>0&&Settings.loading.get()!=Settings.Load.NONE?reach(w,p):w.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(p));
    }
    private void inspectNext(ServerLevel w){
        int bound=(int)site.volume();
        for(int i=0;i<Math.min(10,bound);i++){
            int n=scan/site.width();
            var pos=site.min().offset(scan%site.width(),n%site.height(),n/site.height());
            // The first pass must read every cell. A chunk that is still loading is not air.
            if(!checked&&w.isInWorldBounds(pos)&&w.getWorldBorder().isWithinBounds(pos)&&!access(w,pos))break;
            inspect(w,pos);
            if(!checked&&micro>0&&i==0){renew(w);changed();}
            if(++scan==bound){scan=0;if(!checked){checked=true;changed();}}
        }
    }
    private void removeObsolete(ServerLevel w,Map<BlockPos,Job> jobs,boolean place){
        for(var it=jobs.values().iterator();it.hasNext();){
            var job=it.next();
            if(!access(w,job.pos))continue;
            inspect(w,job.pos);
            if(place?assembly.contains(job.pos):excavate&&demolition.contains(job.pos))continue;
            it.remove();cancel(w,job);visual=true;
        }
    }
    // A material can be replaced with a different variant of the very same item
    // and count (pipe colour, components on a modded block).
    // Remember exact contents only while blocked. Never hold live inventory stacks.
    private static final class Stock {
        final ItemStack[] parts=new ItemStack[27];
        final int[] amounts;
        final String[] fluids;
        Stock(Construction c){
            for(int i=0;i<parts.length;i++)parts[i]=c.getItem(c.resources+i).copy();
            amounts=new int[c.tanks.size()];
            fluids=new String[amounts.length];
            for(int i=0;i<amounts.length;i++){
                var t=c.tanks.get(i);amounts[i]=t.amount();fluids[i]=t.fluid();
            }
        }
        boolean matches(Construction c){
            for(int i=0;i<parts.length;i++)
                if(!ItemStack.matches(parts[i],c.getItem(c.resources+i)))return false;
            if(c.tanks.size()!=amounts.length)return false;
            for(int i=0;i<amounts.length;i++){
                var t=c.tanks.get(i);
                if(amounts[i]!=t.amount()||!Objects.equals(fluids[i],t.fluid()))return false;
            }
            return true;
        }
    }
    private void waitForStock(){
        if(blocked==null||!blocked.matches(this))blocked=new Stock(this);
    }
    private void schedule(ServerLevel w){
        if(excavate&&cutting.size()<MAX)for(var p:demolition){
            if(cutting.containsKey(p))continue;
            if(!access(w,p))break;
            cutting.put(p,new Job(p,null,Works.cost(w,p)));visual=true;
            if(cutting.size()==MAX)break;
        }
        if(!cutting.isEmpty()||building.size()>=MAX||assembly.isEmpty())return;
        if(blocked!=null&&w.getGameTime()%20!=0&&blocked.matches(this))return;
        if(!available()){waitForStock();return;}
        int n=building.size();
        for(var p:assembly){
            if(building.containsKey(p)||!canSupply(p))continue;
            if(!access(w,p))break;
            if(!ready(w,p))continue;
            var bundle=reserve(w,p);if(bundle==null)continue;
            building.put(p,new Job(p,bundle,(long)(Math.sqrt(p.distSqr(worldPosition))*10*MJ)));
            visual=true;
            if(building.size()>=MAX||!available())break;
        }
        if(n==building.size())waitForStock();else blocked=null;
    }
    private boolean execute(ServerLevel w,Map<BlockPos,Job> queue,long budget){
        boolean did=false;
        for(var it=queue.values().iterator();it.hasNext();){
            var job=it.next();var p=job.pos;if(!w.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(p)))continue;
            if(job.cargo==null){
                if(!Works.canMine(w,p))continue;
                long cost=Math.max(1,Works.cost(w,p));
                if(cost!=job.cost){job.cost=cost;visual=true;}
            }
            long add=Math.clamp(job.cost-job.paid,0L,Math.min(micro,budget/queue.size()));
            if(add>0){micro-=add;job.paid+=add;did=true;}
            if(job.paid<job.cost){
                if(add>0&&job.cargo==null)w.destroyBlockProgress(p.hashCode(),p,(int)(job.paid*9/job.cost));
                continue;
            }
            boolean ok;
            if(job.cargo==null){
                w.destroyBlockProgress(p.hashCode(),p,-1);
                ok=Works.harvest(w,p,false)!=null;
            }else ok=place(w,job);
            if(!ok)cancel(w,job);
            inspect(w,p);it.remove();visual=true;
        }
        return did;
    }
    @Override protected boolean work(ServerLevel w){
        boolean did=false;
        if(before(w)&&site!=null&&enabled()){
            inspectNext(w);
            removeObsolete(w,cutting,false);removeObsolete(w,building,true);
            schedule(w);
            long max=Math.min(RATE,(long)((double)RATE*(micro+RATE/10)/(limit*2)));
            did=execute(w,cutting,max);did|=execute(w,building,max);
            boolean done=checked&&(!excavate||demolition.isEmpty())&&assembly.isEmpty()&&cutting.isEmpty()&&building.isEmpty();
            boolean finish=after(w,done);if(finish!=complete){complete=finish;visual=true;}
            if(complete||micro==0)releaseWorkArea();
        }else releaseWorkArea();
        if(did)active(w);
        if(visual||fluidChanged(w,Settings.updateFactor())){
            visual=false;changed();sync();
        }else if(did){
            moving=true;super.sync();
        }
        return did;
    }
    @Override public void action(int event,Player p){
        if(event==60){excavate=!excavate;complete=false;changed();return;}
        super.action(event,p);
    }
    @Override public void readings(Readings data){
        super.readings(data);
        data.put(A,excavate?1:0);data.put(B,leftToBreak());data.put(C,leftToPlace());data.put(D,complete?1:0);
        if(site!=null){data.put(E,site.width());data.put(F,site.height());data.put(G,site.depth());}
        data.put(H,control());data.put(I,cutting.size());data.put(J,building.size());
    }
    protected int position(BlockPos pos){
        var p=pos.subtract(site.min());return (p.getZ()*site.height()+p.getY())*site.width()+p.getX();
    }
    private BlockPos cell(int n){
        int rest=n/site.width();return site.min().offset(n%site.width(),rest%site.height(),rest/site.height());
    }
    protected Set<BlockPos> requiredPositions(){
        var values=new HashSet<>(assembly);values.addAll(demolition);values.addAll(fluids);return values;
    }
    private void saveJobs(ValueOutput out,boolean display){
        if(site==null)return;
        out.store("Site",Area.CODEC,site);
        var list=out.childrenList("Tasks");
        for(var jobs:List.of(cutting,building))for(var j:jobs.values()){
            var v=list.addChild();
            v.putInt("Position",position(j.pos));v.putLong("Paid",j.paid);v.putLong("Cost",j.cost);
            if(j.cargo!=null){
                v.putBoolean("Place",true);
                if(display){
                    var s=j.cargo.display();if(!s.isEmpty())v.store("Display",ItemStack.CODEC,s);
                }else{
                    v.store("Materials",ItemStack.CODEC.listOf(),j.cargo.items);
                    v.putString("Liquid",j.cargo.fluid);v.putInt("Quantity",j.cargo.amount);
                }
            }
        }
        if(!display){
            out.putBoolean("Scanned",checked);out.putBoolean("Complete",complete);
            out.putInt("Check",scan);
            if(!assembly.isEmpty())out.putIntArray("Build",assembly.stream().mapToInt(this::position).toArray());
            if(!demolition.isEmpty())out.putIntArray("Break",demolition.stream().mapToInt(this::position).toArray());
            if(!fluids.isEmpty())out.putIntArray("LiquidCells",fluids.stream().mapToInt(this::position).toArray());
        }
    }
    private void restoreSet(ValueInput in,String key,Set<BlockPos> set){
        in.getIntArray(key).ifPresent(a->{for(int i:a)if(i>=0&&i<site.volume())set.add(cell(i));});
    }
    private void loadJobs(ValueInput in,boolean display){
        var prev=display?new HashMap<>(building):Map.<BlockPos,Job>of();
        cutting.clear();building.clear();
        site=in.read("Site",Area.CODEC).orElse(null);
        if(!valid(site)){site=null;return;}
        if(!display){
            center=BlockPos.containing(site.bounds().getCenter());
            assembly.clear();demolition.clear();fluids.clear();
            restoreSet(in,"Build",assembly);restoreSet(in,"Break",demolition);restoreSet(in,"LiquidCells",fluids);
            complete=in.getBooleanOr("Complete",false);checked=in.getBooleanOr("Scanned",false);
            scan=Math.floorMod(in.getIntOr("Check",0),(int)site.volume());
        }
        for(var v:in.childrenListOrEmpty("Tasks")){
            int i=v.getIntOr("Position",-1);if(i<0||i>=site.volume())continue;
            var p=cell(i);boolean place=v.getBooleanOr("Place",false);
            var queue=place?building:cutting;if(queue.size()>=MAX)continue;
            Bundle cargo=null;
            if(place){
                if(display){
                    var stack=v.read("Display",ItemStack.CODEC).orElse(ItemStack.EMPTY);
                    cargo=stack.isEmpty()?Bundle.EMPTY:new Bundle(stack);
                }else cargo=new Bundle(v.read("Materials",ItemStack.CODEC.listOf()).orElse(List.of()),
                    v.getStringOr("Liquid",""),Math.max(0,v.getIntOr("Quantity",0)));
            }
            var j=new Job(p,cargo,v.getLongOr("Cost",1));
            j.paid=Math.clamp(v.getLongOr("Paid",0),0L,j.cost);
            if(prev.containsKey(p))j.prev=prev.get(p).paid;
            queue.put(p,j);
        }
        if(display){
            queueId=in.getIntOr("QueueId",0);
            moveRobot();
        }
    }
    private void moveRobot(){
            clientAt=level!=null?level.getGameTime():0;
            oldRobot=robot;robot=null;
            if(!cutting.isEmpty()){
                double x=0,z=0;int y=Integer.MIN_VALUE;
                for(var p:cutting.keySet()){x+=p.getX()+.5;z+=p.getZ()+.5;y=Math.max(y,p.getY());}
                robot=new Vec3(x/cutting.size(),y+3,z/cutting.size());
                if(oldRobot!=null)robot=oldRobot.lerp(robot,.25);
            }
    }
    // Joining viewers receive a complete vanilla getUpdateTag. Between queue changes
    // broadcast only the paid work, in LinkedHashMap order. The server still ticks at 20 Hz.
    @Override protected final void sync(){
        full=true;queueId++;super.sync();
    }
    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket(){
        boolean delta=moving&&!full;
        full=moving=false;
        if(!delta)return super.getUpdatePacket();
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this,(b,reg)->{
            var data=new CompoundTag();data.putInt("QueueId",queueId);
            var paid=new long[cutting.size()+building.size()];int i=0;
            for(var job:cutting.values())paid[i++]=job.paid;
            for(var job:building.values())paid[i++]=job.paid;
            data.putLongArray("PaidWork",paid);
            return data;
        });
    }
    @Override public void onDataPacket(net.minecraft.network.Connection connection,ValueInput in){
        var paid=in.read("PaidWork",com.mojang.serialization.Codec.LONG_STREAM).map(java.util.stream.LongStream::toArray).orElse(null);
        if(paid==null){super.onDataPacket(connection,in);return;}
        if(in.getIntOr("QueueId",-1)!=queueId||paid.length!=cutting.size()+building.size())return;
        int i=0;
        for(var jobs:List.of(cutting,building))for(var j:jobs.values()){
            j.prev=j.paid;j.paid=Math.clamp(paid[i++],0L,j.cost);
        }
        moveRobot();
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);out.putBoolean("Excavate",excavate);saveJobs(out,false);
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);excavate=in.getBooleanOr("Excavate",true);loadJobs(in,false);
    }
    @Override protected void writeDisplay(CompoundTag tag,HolderGetter.Provider registries){
        super.writeDisplay(tag,registries);
        var out=TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING,registries);
        saveJobs(out,true);tag.merge(out.buildResult());tag.putInt("QueueId",queueId);
    }
    @Override public void handleUpdateTag(ValueInput in){super.handleUpdateTag(in);loadJobs(in,true);}
}