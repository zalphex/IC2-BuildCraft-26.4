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


import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.neoforge.transfer.*;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.*;

/** A stack traverses an arm, chooses its route at the centre, then traverses an exit arm.
 * Only the adjacent pipe owns it after handover. Failed faces remain excluded for this visit. */
public class ItemDuct extends ResourceDuct {
    @Override public void template(int i,ItemStack sample){
        super.template(i,sample);
        if(owner==null||!material.equals("diamond")||i<0||i>=54||sample.isEmpty())return;
        int filled=0;
        for(int j=i/9*9;j<(i/9+1)*9;j++)if(!ghost(j).isEmpty())filled++;
        if(filled>=7)Milestones.grant(this,"too_many_pipe_filters");
    }
    public record Journey(ItemStack stack,Direction side,int dye,boolean inward,int tried,double speed,
                          double length,int duration,long end) {
        public double offset(double time){
            double amount=duration==0?0:Math.clamp((end-time)/duration,0,1);
            return length*(inward?amount:1-amount);
        }
        boolean merge(Journey other){
            if(inward!=other.inward||dye!=other.dye||side!=other.side||Math.abs(end-other.end)>=4||
                stack.getCount()+other.stack.getCount()>stack.getMaxStackSize()||
                !ItemStack.isSameItemSameComponents(stack,other.stack))return false;
            stack.grow(other.stack.getCount());return true;
        }
    }
    private final ArrayList<Journey> moving=new ArrayList<>(0);
    private long next=Long.MAX_VALUE;
    private boolean notify,rebase;
    private final int[] presets;
    private final long[] activeUntil;
    private int current=-1;
    public ItemDuct(BlockPos p,BlockState s){
        super(p,s);
        presets=material.equals("emzuli")?new int[]{-1,-1,-1,-1}:null;
        activeUntil=presets!=null?new long[]{-1,-1,-1,-1}:null;
    }
    public List<Journey> loads(){return Collections.unmodifiableList(moving);}
    public int amount(){int count=0;for(var j:moving)count+=j.stack.getCount();return count;}
    public boolean contains(ItemStack sample){
        for(var j:moving)if(sample.isEmpty()||StockList.matches(sample,j.stack))return true;
        return false;
    }
    private long now(){return level==null?0:level.getGameTime();}
    public int activeSlots(){
        if(presets==null)return 0;
        int n=0;long stamp=now();for(int i=0;i<4;i++)if(activeUntil[i]>=stamp)n|=1<<i;
        return n;
    }
    public void enablePreset(int slot){if(presets!=null&&slot>=0&&slot<4)activeUntil[slot]=now()+1;}
    private int preset(int from,boolean advance){
        int bits=activeSlots();if(bits==0)return -1;
        if(!advance&&from>=0&&(bits&(1<<from))!=0&&!ghost(from).isEmpty())return from;
        for(int i=1;i<=4;i++){
            int n=(from+i)&3;
            if((bits&(1<<n))!=0&&!ghost(n).isEmpty())return n;
        }
        return -1;
    }
    @Override public int currentFilter(){return presets==null?filter:current;}
    @Override public void action(int event,Player p){
        if(presets!=null&&event>=0&&event<8){
            int i=event%4;presets[i]=Math.floorMod(presets[i]+1+(event>=4?-1:1),17)-1;changed();
        }else super.action(event,p);
    }
    @Override public void readings(Readings data){
        super.readings(data);
        if(presets!=null){data.put(Readings.B,activeSlots());for(int i=0;i<4;i++)data.put(Readings.C+i,presets[i]);}
    }
    private int nextFilter(int start,boolean advance){
        if(!advance&&!ghost(start).isEmpty())return start;
        for(int i=1;i<=9;i++)if(!ghost((start+i)%9).isEmpty())return (start+i)%9;
        return start;
    }
    private boolean matches(ItemStack sample,int slot){
        if(presets!=null||mode==2)return StockList.matches(ghost(slot),sample);
        boolean any=false;
        for(int i=0;i<9;i++){
            var s=ghost(i);if(s.isEmpty())continue;
            any=true;if(StockList.matches(s,sample))return mode==0;
        }
        return !any||mode==1;
    }
    private record Shipment(ItemStack stack,Direction side,int dye){}
    private record Order(int count,int filter,int preset){}
    private final class Dispatch extends SnapshotJournal<Order>{
        private final List<Shipment> queue=new ArrayList<>(1);
        void stage(TransactionContext tx,Shipment shipment){updateSnapshots(tx);queue.add(shipment);}
        @Override protected Order createSnapshot(){return new Order(queue.size(),filter,current);}
        @Override protected void revertToSnapshot(Order previous){
            queue.subList(previous.count,queue.size()).clear();filter=previous.filter;current=previous.preset;
        }
        @Override protected void onRootCommit(Order previous){
            for(var shipment:queue)enter(shipment.stack,shipment.side,shipment.dye,.08);
            queue.clear();if(level instanceof ServerLevel w)active(w);
        }
    }
    private Dispatch dispatch;
    @Override protected int pull(ServerLevel w,BlockPos from,Direction side,int max,boolean simulate,TransactionContext parent){
        int slot=0,dye=-1;
        boolean diamond=material.equals("diamond_wood");
        if(diamond){max=1;slot=nextFilter(filter,false);}
        if(presets!=null){
            slot=preset(current,false);if(slot<0)return 0;
            dye=presets[slot];
        }
        var source=Transport.items(w,from,side.getOpposite());
        if(source==null||!canEnter(side,dye))return 0;
        for(int i=0;i<source.size();i++){
            var r=source.getResource(i);if(r.isEmpty()||source.getAmountAsLong(i)<=0)continue;
            var sample=r.toStack();if((diamond||presets!=null)&&!matches(sample,slot))continue;
            int n;
            try(var tx=Transaction.open(parent)){
                n=source.extract(i,r,Math.min(max,sample.getMaxStackSize()),tx);
                if(n<=0)continue;
                if(simulate)return n;
                tx.commit();
            }
            if(parent==null)enter(sample.copyWithCount(n),side,dye,.08);
            else{
                if(dispatch==null)dispatch=new Dispatch();
                dispatch.stage(parent,new Shipment(sample.copyWithCount(n),side,dye));
            }
            if(diamond)filter=nextFilter(slot,mode==2);
            if(presets!=null)current=preset(slot,true);
            return n;
        }
        return 0;
    }
    protected boolean canEnter(Direction side,int dye){return connected(side)&&allowsExit(side,dye)&&!isRemoved();}
    private double distance(Direction side){
        return !connected(side)?.25:pipe(side)==null?.75:.5;
    }
    private void enter(ItemStack s,Direction side,int dye,double speed){
        travel(s,side,inColor(side,dye),true,1<<side.ordinal(),speed,distance(side),true);
    }
    protected int inColor(Direction side,int dye){
        var plug=plug(side);return plug!=null&&plug.lens?plug.dye:dye;
    }
    protected int outColor(Direction side,int dye){return inColor(side,dye);}
    protected boolean allowsExit(Direction side,int dye){
        var p=plug(side);
        return p==null||!p.solid()&&(!p.filter||dye==-1||p.dye==dye);
    }
    protected final void force(ItemStack s,Direction face,double speed){
        travel(s,face,-1,true,1<<face.ordinal(),speed,0,false);
    }
    private void travel(ItemStack s,Direction side,int dye,boolean inward,int tried,double speed,double length,boolean merge){
        if(s.isEmpty())return;
        if(rebase)rebase();
        speed=Math.clamp(speed,.01,1);
        int ticks=(int)Math.ceil(length/speed);
        var j=new Journey(s,side,dye,inward,tried,speed,length,ticks,now()+ticks);
        changed();notify=true;
        if(merge)for(var other:moving)if(other.merge(j))return;
        moving.add(j);next=Math.min(next,j.end);
    }
    public int inject(ItemStack s,Direction from,int dye,double speed,boolean simulate){
        if(!(level instanceof ServerLevel)||s.isEmpty()||!canEnter(from,dye))return 0;
        int n=Math.min(s.getCount(),s.getMaxStackSize());
        if(!simulate)enter(s.copyWithCount(n),from,dye,speed);
        return n;
    }
    @Override public ResourceHandler<ItemResource> itemHandler(Direction side){
        return side==null?null:new Input(side);
    }
    /** External transfer operations can run multiple simulations or nested transactions.
     * Merge only after root commit, when a rollback can no longer mutate an existing journey. */
    final class Input extends SnapshotJournal<Integer> implements ResourceHandler<ItemResource> {
        private final Direction side;
        private final ArrayList<ItemStack> staged=new ArrayList<>(0);
        Input(Direction side){this.side=side;}
        public int size(){return 1;}
        public long getAmountAsLong(int i){return 0;}
        public long getCapacityAsLong(int i,ItemResource r){return r.isEmpty()?64:r.toStack().getMaxStackSize();}
        public ItemResource getResource(int i){return ItemResource.EMPTY;}
        public boolean isValid(int i,ItemResource r){return canEnter(side,-1);}
        public int extract(int i,ItemResource r,int n,TransactionContext tx){return 0;}
        public int insert(int i,ItemResource r,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(r,n);
            if(n<=0||!isValid(i,r)||!(level instanceof ServerLevel))return 0;
            n=Math.min(n,r.toStack().getMaxStackSize());
            updateSnapshots(tx);staged.add(r.toStack(n));return n;
        }
        @Override protected Integer createSnapshot(){return staged.size();}
        @Override protected void revertToSnapshot(Integer p){staged.subList(p,staged.size()).clear();}
        @Override protected void onRootCommit(Integer before){
            for(var stack:staged)enter(stack,side,-1,.01);
            staged.clear();
        }
    }

    private double adjust(double speed){
        double target=.01;
        double delta=switch(material){
            case "gold"->{target=.25;yield .07;}
            case "stone"->.008;
            case "quartz"->.002;
            case "cobblestone"->.02;
            default->{target=Math.min(.03,speed);yield .008;}
        };
        return speed<target?Math.min(target,speed+delta):Math.max(target,speed-delta);
    }
    private int weight(Direction side,ItemStack stack){
        boolean has=false;int count=0,start=side.ordinal()*9;
        for(int i=start;i<start+9;i++){
            var s=ghost(i);if(s.isEmpty())continue;
            has=true;if(StockList.matches(s,stack))count+=s.getCount();
        }
        return count==0&&has?-1:count;
    }
    private static int gcd(int a,int b){
        while(b>0){int t=a%b;a=b;b=t;}return a;
    }
    private void send(Journey j,int dye,Direction dir,double speed,int count){
        if(material.equals("daizuli")&&dye>=0&&count>0&&Milestones.extra())Milestones.grant(this,"categorizing_with_colors");
        if(count>0)travel(count==j.stack.getCount()?j.stack:j.stack.copyWithCount(count),dir,dye,false,j.tried,speed,distance(dir),false);
    }
    private void split(ServerLevel world,Journey j,int dye,int mask,int[] weights,double speed){
        int sum=0,hcf=0;
        for(int n:weights)if(n>0){sum+=n;hcf=gcd(hcf,n);}
        if(sum==0){
            for(int i=0;i<6;i++)if((mask&(1<<i))!=0){weights[i]=1;sum++;}
        }else if(hcf>1){
            sum/=hcf;
            for(int i=0;i<6;i++)weights[i]/=hcf;
        }
        int count=j.stack.getCount(),whole=count/sum;
        int[] pieces=new int[6];
        for(int i=0;i<6;i++)pieces[i]=whole*weights[i];
        for(int r=count%sum;r>0;r--){
            int rand=world.getRandom().nextInt(sum);
            for(int i=0;i<6;i++)if((rand-=weights[i])<0){pieces[i]++;break;}
        }
        for(int i=0;i<6;i++)send(j,dye,ALL[i],speed,pieces[i]);
    }
    private void center(ServerLevel w,Journey j){
        if(material.equals("void"))return;
        int dye=material.equals("lapis")?paint:j.dye;
        int[] weights=material.equals("diamond")?new int[6]:null;
        int mask=0,preferred=0,best=Integer.MIN_VALUE;
        for(var d:ALL){
            int bit=1<<d.ordinal();
            if(j.side==d||(j.tried&bit)!=0||!connected(d)||!allowsExit(d,dye))continue;
            if(iron()&&selected!=d||material.equals("daizuli")&&(paint==dye)!=(selected==d))continue;
            if(weights!=null){
                int n=weight(d,j.stack);if(n<0)continue;
                weights[d.ordinal()]=n;
            }
            var plug=plug(d);
            int priority=material.equals("clay")&&pipe(d)==null?100:0;
            if(plug!=null&&plug.filter)priority+=plug.dye==dye?1:-1;
            if(priority>best){best=priority;preferred=0;}
            if(priority==best)preferred|=bit;
            mask|=bit;
        }
        if(preferred!=0&&weights==null)mask=preferred;
        if(mask==0){
            if(iron())mask=1<<j.side.ordinal();
            else {drop(w,j.stack,j.side.getOpposite(),j.speed);return;}
        }
        var speed=adjust(j.speed);
        int n=Integer.bitCount(mask);
        if(weights!=null&&n>1)split(w,j,dye,mask,weights,speed);
        else{
            if(n>1)for(int r=w.getRandom().nextInt(n);r>0;r--)mask&=mask-1;
            send(j,dye,ALL[Integer.numberOfTrailingZeros(mask)],speed,j.stack.getCount());
        }
    }
    private void end(ServerLevel w,Journey j){
        var d=j.side;int moved=0;var stack=j.stack;
        int dye=outColor(d,j.dye);
        if(connected(d)&&allowsExit(d,j.dye)){
            var pos=worldPosition.relative(d);var back=d.getOpposite();
            if(pipe(d) instanceof ItemDuct other){
                if(links(other))moved=other.inject(stack,back,dye,j.speed,false);
            }else if(w.isLoaded(pos)){
                moved=Transport.insert(Transport.items(w,pos,back),stack,stack.getCount(),false);
            }
        }
        if(moved>=stack.getCount())return;
        if(moved>0)stack.shrink(moved);
        travel(stack,d,dye,true,j.tried|1<<d.ordinal(),j.speed,distance(d),false);
    }
    protected void drop(ServerLevel w,ItemStack stack,Direction motion,double speed){
        var center=Vec3.atCenterOf(worldPosition);
        var p=center.relative(motion,.5);var v=Vec3.ZERO.relative(motion,(speed+.01)*2);
        var e=new ItemEntity(w,p.x,p.y,p.z,stack,v.x,v.y,v.z);
        recordDrop(e);w.addFreshEntity(e);
    }
    protected void recordDrop(ItemEntity item){}
    private void rebase(){
        long stamp=now();next=Long.MAX_VALUE;
        moving.replaceAll(j->new Journey(j.stack,j.side,j.dye,j.inward,j.tried,j.speed,j.length,j.duration,j.end+stamp));
        for(var j:moving)next=Math.min(next,j.end);
        rebase=false;notify=true;
    }
    @Override protected boolean flow(ServerLevel w){
        if(rebase)rebase();
        if(current>=0&&presets!=null&&(activeSlots()&(1<<current))==0){current=preset(current,true);changed();}
        if(!moving.isEmpty()){
            renew(w);
            if(next<=now()){
                next=Long.MAX_VALUE;
                ArrayList<Journey> ready=new ArrayList<>();
                long stamp=now();
                moving.removeIf(j->{
                    if(j.end<=stamp){ready.add(j);return true;}
                    next=Math.min(next,j.end);return false;
                });
                changed();notify=true;
                for(var j:ready)if(j.inward)center(w,j);else end(w,j);
            }
        }
        if(notify){notify=false;sync();}
        return !moving.isEmpty();
    }
    @Override public void addDrops(List<ItemStack> drops){
        super.addDrops(drops);
        for(var j:moving)drops.add(j.stack.copy());
    }
    private void saveItems(ValueOutput out,boolean display){
        if(moving.isEmpty())return;
        var list=out.childrenList("Travelling");
        long base=display||rebase?0:now();
        for(var j:moving){
            var v=list.addChild();
            v.store("Stack",ItemStack.CODEC,j.stack);
            v.putInt("Side",j.side.ordinal());v.putInt("Dye",j.dye);v.putBoolean("In",j.inward);
            if(!display)v.putInt("Tried",j.tried);
            v.putDouble("Speed",j.speed);v.putDouble("Length",j.length);
            v.putInt("Duration",j.duration);v.putLong("End",j.end-base);
        }
    }
    private void loadItems(ValueInput in,boolean display){
        moving.clear();next=Long.MAX_VALUE;
        for(var v:in.childrenListOrEmpty("Travelling")){
            var stack=v.read("Stack",ItemStack.CODEC).orElse(ItemStack.EMPTY);
            if(stack.isEmpty())continue;
            int side=v.getIntOr("Side",-1);if(side<0||side>=6)continue;
            var j=new Journey(stack,ALL[side],Math.clamp(v.getIntOr("Dye",-1),-1,15),v.getBooleanOr("In",false),
                v.getIntOr("Tried",0)&63,v.getDoubleOr("Speed",.01),v.getDoubleOr("Length",.5),
                v.getIntOr("Duration",0),v.getLongOr("End",0));
            moving.add(j);next=Math.min(next,j.end);
        }
        rebase=!display&&!moving.isEmpty();
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);loadItems(in,false);
        if(presets!=null){
            current=Math.clamp(in.getIntOr("Preset",-1),-1,3);
            for(int i=0;i<4;i++)presets[i]=Math.clamp(in.getIntOr("Dye"+i,-1),-1,15);
        }
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);saveItems(out,false);
        if(presets!=null){
            out.putInt("Preset",current);
            for(int i=0;i<4;i++)out.putInt("Dye"+i,presets[i]);
        }
    }
    @Override protected void writeDisplay(CompoundTag tag,HolderGetter.Provider registries){
        super.writeDisplay(tag,registries);
        if(!moving.isEmpty()){
            var out=TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING,registries);
            saveItems(out,true);tag.merge(out.buildResult());
        }
    }
    @Override public void handleUpdateTag(ValueInput in){super.handleUpdateTag(in);loadItems(in,true);}
}
