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
import net.neoforged.neoforge.transfer.item.ItemResource;
import static industry.ic2.Readings.*;

public final class Builder extends Construction {
    private List<BlockPos> path=List.of(),bases=List.of();
    private int step,page;
    private Snapshot plan;
    private Snapshot.Plan placement;
    private String key="";
    private boolean resume;
    private long retry,nextFixtures;
    private final Map<ItemResource,Integer> needs=new LinkedHashMap<>();
    private List<Fixture> missing=List.of();
    private List<ItemStack> shopping;
    public Builder(BlockPos p,BlockState s){
        super(p,s,1);
        for(int i=1;i<=4;i++)addTank("tank"+i,8000,true,true,f->true);
    }
    public int current(){return step;}
    public int steps(){return bases.size();}
    public List<BlockPos> path(){return path;}
    public Snapshot.Plan placement(){return placement;}
    @Override public boolean canPlaceItem(int slot,ItemStack s){return slot==0?Card.header(s)!=null:slot>0&&slot<28;}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack s,Direction face){return true;}
    @Override public void placed(net.minecraft.world.entity.LivingEntity user,ItemStack stack){
        super.placed(user,stack);
        if(level instanceof ServerLevel w&&w.getBlockEntity(worldPosition.relative(facing().getOpposite())) instanceof Marker m&&m.path){
            var route=m.route();
            if(route.size()>=2){path=List.copyOf(route);m.take();changed();sync();}
        }
        prepare();
    }
    public static List<BlockPos> interpolate(List<BlockPos> nodes){
        if(nodes.size()<2)return List.copyOf(nodes);
        var result=new ArrayList<BlockPos>();result.add(nodes.getFirst().immutable());
        for(int i=1;i<nodes.size();i++){
            var p=nodes.get(i-1);var d=nodes.get(i).subtract(p);
            int x=Math.abs(d.getX()),y=Math.abs(d.getY()),z=Math.abs(d.getZ()),steps=x+y+z;
            int a=steps/2,b=a,c=a;
            for(int j=0;j<steps;j++){
                a+=x;b+=y;c+=z;
                if(a<steps&&b<steps&&c<steps)continue;
                p=p.offset(a>=steps?Integer.signum(d.getX()):0,b>=steps?Integer.signum(d.getY()):0,c>=steps?Integer.signum(d.getZ()):0);
                if(a>=steps)a-=steps;if(b>=steps)b-=steps;if(c>=steps)c-=steps;
                result.add(p);
            }
        }
        return List.copyOf(result);
    }
    private void prepare(){
        bases=path.size()>1?interpolate(path):List.of(worldPosition.relative(facing().getOpposite()));
        step=Math.min(step,bases.size()-1);
    }
    private void apply(ServerLevel w,boolean continueTasks){
        page=0;nextFixtures=0;needs.clear();missing=List.of();shopping=null;
        if(bases.isEmpty())prepare();
        placement=plan==null?null:plan.plan(w.registryAccess(),bases.get(step),facing());
        var bounds=placement==null?null:placement.bounds;
        if(!continueTasks||!Objects.equals(site,bounds))assign(bounds);
        else if(placement!=null)for(var pos:requiredPositions())onDifference(pos,false,true);
        int part=plan==null?0:plan.template?2:1;
        var state=getBlockState();
        if(state.getValue(StationBlock.BLUEPRINT)!=part)w.setBlockAndUpdate(worldPosition,state.setValue(StationBlock.BLUEPRINT,part));
        changed();sync();
    }
    private boolean updateCard(ServerLevel world){
        var s=getItem(0);String id=Card.keyOf(s);
        if(!resume&&id.equals(key)&&(plan!=null||id.isEmpty()||world.getGameTime()<retry))return plan!=null;
        boolean reload=resume&&id.equals(key);resume=false;
        if(!reload)step=0;
        key=id;retry=world.getGameTime()+100;
        var h=Card.header(s);plan=h==null?null:Plans.load(key,world.registryAccess());
        if(plan!=null&&h.template()!=plan.template)plan=null;
        apply(world,reload);return plan!=null;
    }
    @Override protected boolean enabled(){return placement!=null;}
    @Override protected boolean wanted(BlockPos p){return placement.wanted(p);}
    @Override protected boolean correct(ServerLevel w,BlockPos p){
        return plan.template?super.correct(w,p):placement.stamp(p).correct(w,p);
    }
    @Override protected boolean placeable(ServerLevel w,BlockPos p){
        return plan.template?super.placeable(w,p):placement.stamp(p).placeable(w,p);
    }
    @Override protected boolean ready(ServerLevel w,BlockPos p){
        if(plan.template)return super.ready(w,p);
        var stamp=placement.stamp(p);
        if(!stamp.ready(w,p))return false;
        // A supporting block that is still scheduled for replacement must settle first.
        var below=p.below();
        if(site.contains(below)&&placement.wanted(below)&&!placement.stamp(below).correct(w,below)
                &&!stamp.state().isSolidRender())return false;
        return true;
    }
    @Override protected boolean canSupply(BlockPos p){
        if(plan.template||level.isLoaded(p))return true;
        var bill=placement.stamp(p).cost();
        if(bill.amount()>0){
            int total=0;for(var t:tanks)total+=t.available(bill.fluid());
            if(total<bill.amount())return false;
        }
        return Materials.select(this,resources,27,bill.items())!=null;
    }
    @Override protected boolean available(){return !plan.template||super.available();}
    @Override protected Bundle reserve(ServerLevel w,BlockPos p){
        return plan.template?super.reserve(w,p):Materials.reserve(this,placement.stamp(p).cost());
    }
    @Override protected boolean place(ServerLevel w,Job job){
        if(plan.template)return super.place(w,job);
        var stamp=placement.stamp(job.pos);
        if(!Materials.matches(job.cargo,stamp.cost()))return false;
        var fake=FakePlayerFactory.get(w,PROFILE);
        fake.snapTo(Vec3.atCenterOf(worldPosition),facing().getOpposite().toYRot(),0);
        return stamp.build(w,job.pos,fake,false);
    }
    private void note(ItemStack s,int delta){
        if(s.isEmpty())return;
        var k=ItemResource.of(s);int count=Math.clamp(needs.getOrDefault(k,0)+(long)delta*s.getCount(),0,Integer.MAX_VALUE);
        if(count==0)needs.remove(k);else needs.put(k,count);shopping=null;
    }
    @Override protected void onDifference(BlockPos p,boolean was,boolean now){
        if(placement==null||plan.template||!placement.wanted(p))return;
        var cost=placement.stamp(p).cost();int n=now?1:-1;
        for(var s:cost.items())note(s,n);
        if(cost.amount()>0)note(Stacks.vessel(new ItemStack(Items.BUCKET),cost.fluid()),n);
    }
    public List<ItemStack> remaining(){
        if(shopping!=null)return shopping;
        var sum=new LinkedHashMap<>(needs);
        for(var f:missing)for(var item:f.bill())sum.merge(ItemResource.of(item),item.getCount(),Integer::sum);
        var list=new ArrayList<ItemStack>(sum.size());
        sum.forEach((s,n)->list.add(s.toStack(n)));shopping=List.copyOf(list);
        return shopping;
    }
    private int pages(){return Math.max(1,(remaining().size()+23)/24);}
    @Override public ItemStack panelItem(int i){
        var items=remaining();if(page>=pages())page=0;int slot=i+page*24;
        return slot>=0&&slot<items.size()?items.get(slot):ItemStack.EMPTY;
    }
    @Override public void action(int event,Player p){
        if(event==61||event==62){page=Math.floorMod(page+(event==61?-1:1),pages());return;}
        super.action(event,p);
    }
    @Override public void readings(Readings d){
        super.readings(d);
        d.put(K,step);d.put(L,bases.size());d.put(DETAIL,page);d.put(DETAIL+1,pages());
        d.put(DETAIL+2,plan==null?key.isEmpty()?0:-1:plan.template?2:1);d.put(DETAIL+3,missing.size());
    }
    @Override protected boolean before(ServerLevel w){
        if(!updateCard(w)||!super.before(w))return false;
        if(!plan.template&&w.getGameTime()>=nextFixtures){
            var candidates=w.getEntities((net.minecraft.world.entity.Entity)null,site.bounds(),Fixture::allowed);
            var absent=new ArrayList<Fixture>();
            for(var fixture:placement.fixtures){
                boolean present=false;
                for(var it=candidates.iterator();it.hasNext();){
                    if(fixture.matches(it.next(),placement.origin)){it.remove();present=true;break;}
                }
                if(!present)absent.add(fixture);
            }
            if(!missing.equals(absent)){missing=List.copyOf(absent);shopping=null;complete=false;}
            if(!candidates.isEmpty()){
                if(micro<limit){complete=false;return false;}
                for(var e:candidates){
                    if(!w.mayInteract(FakePlayerFactory.get(w,PROFILE),e.blockPosition()))return false;
                    e.discard();active(w);
                }
            }
            nextFixtures=w.getGameTime()+10;
        }
        return true;
    }
    @Override protected boolean after(ServerLevel w,boolean done){
        if(!done)return false;
        if(!plan.template&&!missing.isEmpty()){
            if(micro<limit)return false;
            var left=new ArrayList<Fixture>();
            var matched=new HashSet<UUID>();
            for(var f:missing){
                var pos=f.at(placement.origin);
                var bill=Materials.select(this,resources,27,f.bill());
                if(!access(w,BlockPos.containing(pos))){left.add(f);continue;}
                var found=w.getEntities((net.minecraft.world.entity.Entity)null,AABB.ofSize(pos,.22,.22,.22),
                    e->Fixture.allowed(e)&&f.matches(e,placement.origin)&&!matched.contains(e.getUUID()));
                if(!found.isEmpty()){matched.add(found.getFirst().getUUID());continue;}
                if(bill==null||!f.spawn(w,placement.origin,FakePlayerFactory.get(w,PROFILE)))left.add(f);
                else{Materials.pay(this,resources,bill);active(w);}
            }
            if(!missing.equals(left)){missing=List.copyOf(left);shopping=null;}
            if(!left.isEmpty())return false;
        }
        if(step+1<bases.size()){step++;apply(w,false);active(w);return false;}
        if(step>0)Milestones.grant(this,"paving_the_way");
        if(site!=null&&site.volume()>=32768&&Milestones.extra())Milestones.grant(this,"start_of_something_big");
        return true;
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);out.putString("Blueprint",key);out.putInt("Step",step);
        if(!path.isEmpty())out.store("Path",BlockPos.CODEC.listOf(),path);
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        key=in.getStringOr("Blueprint","");step=Math.max(0,in.getIntOr("Step",0));
        path=in.read("Path",BlockPos.CODEC.listOf()).orElse(List.of());
        bases=List.of();plan=null;placement=null;resume=true;
    }
    @Override protected void writeDisplay(CompoundTag v,HolderGetter.Provider registries){
        super.writeDisplay(v,registries);
        if(!path.isEmpty())v.store("Path",BlockPos.CODEC.listOf(),path);v.putInt("Step",step);
    }
    @Override public void handleUpdateTag(ValueInput in){
        super.handleUpdateTag(in);path=in.read("Path",BlockPos.CODEC.listOf()).orElse(List.of());step=in.getIntOr("Step",0);
    }
}
