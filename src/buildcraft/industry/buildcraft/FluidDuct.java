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


import net.neoforged.neoforge.transfer.*;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.*;

/** Seven independently delayed sections. All arms in a given pipe share one fluid identity.
 * The queue stores recent additions, so new liquid cannot cross several blocks in a single tick. */
public final class FluidDuct extends ResourceDuct {
    public static final int CENTER=6;
    public final int rate,delay,capacity;
    private final int[] amount=new int[7],cool=new int[7],recent=new int[7];
    private final int[] pending;
    private final Intake[] inputs=new Intake[6];
    private final Journal journal=new Journal();
    private int time;
    private long nextSync;
    private String previousFluid="";
    private boolean visual;
    private String fluid="";
    private final int[] last=new int[7],target=new int[7];
    private long previousTick,interval;
    FluidDuct(BlockPos pos,BlockState s){
        super(pos,s);
        rate=Settings.rate(spec);delay=spec.parameter();
        capacity=Math.max(1000,rate*10);pending=new int[delay*7];
    }
    public String liquid(){return fluid;}
    public int amount(int section){return amount[section];}
    public int direction(int section){return Integer.signum(cool[section]);}
    public int total(){int n=0;for(int a:amount)n+=a;return n;}
    public float visible(int i,double gameTime){
        if(interval<=0)return amount[i];
        return (float)(last[i]+(target[i]-last[i])*Math.clamp((gameTime-previousTick)/interval,0,1));
    }
    private int space(int i){return Math.max(0,Math.min(capacity-amount[i],rate-pending[time*7+i]));}
    private int ready(int i){return Math.min(rate,Math.max(0,amount[i]-recent[i]));}
    private void receive(int i,int n){amount[i]+=n;pending[time*7+i]+=n;recent[i]+=n;visual=true;}
    private void transfer(int i,int j,int n){
        amount[i]-=n;moved=true;
        if(j>=0)receive(j,n);
        visual=true;
    }
    private boolean compatible(String name){return !name.isEmpty()&&(fluid.isEmpty()||fluid.equals(name));}
    private boolean acceptFluid(Direction side,String name){
        return !isRemoved()&&connected(side)&&(!iron()||selected!=side)&&!blocked(side)&&cool[side.ordinal()]<=0&&compatible(name);
    }
    private record Undo(int face,int n,int direction,String liquid){}
    private final class Journal extends SnapshotJournal<Integer>{
        private final ArrayList<Undo> entries=new ArrayList<>(0);
        @Override protected Integer createSnapshot(){return entries.size();}
        void add(TransactionContext tx,int i,String name,int n){
            updateSnapshots(tx);entries.add(new Undo(i,n,cool[i],fluid));fluid=name;receive(i,n);if(i!=CENTER)cool[i]=-60;
        }
        @Override protected void revertToSnapshot(Integer p){
            while(entries.size()>p){
                var u=entries.removeLast();int i=u.face;
                pending[time*7+i]-=u.n;recent[i]-=u.n;amount[i]-=u.n;fluid=u.liquid;cool[i]=u.direction;
            }
        }
        @Override protected void onRootCommit(Integer p){entries.clear();changed();visual=true;if(level instanceof ServerLevel w)active(w);}
    }
    private final class Intake implements ResourceHandler<FluidResource>{
        final Direction side;
        final int index;
        Intake(Direction side){this.side=side;index=side.ordinal();}
        public int size(){return 1;}
        public long getAmountAsLong(int i){return amount[index];}
        public long getCapacityAsLong(int i,FluidResource r){return capacity;}
        public FluidResource getResource(int i){return amount[index]>0?Transport.fluid(fluid):FluidResource.EMPTY;}
        public boolean isValid(int i,FluidResource r){return r.isComponentsPatchEmpty()&&acceptFluid(side,Transport.id(r));}
        public int extract(int i,FluidResource r,int n,TransactionContext tx){return 0;}
        public int insert(int i,FluidResource r,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(r,n);
            if(!isValid(i,r)||(n=Math.min(n,space(index)))<=0)return 0;
            journal.add(tx,index,Transport.id(r),n);return n;
        }
    }
    @Override public ResourceHandler<FluidResource> fluidHandler(Direction side){
        if(side==null)return null;
        int i=side.ordinal();
        if(inputs[i]==null)inputs[i]=new Intake(side);
        return inputs[i];
    }
    private boolean filter(String name){
        if(!material.equals("diamond_wood"))return true;
        boolean any=false;
        for(int i=0;i<9;i++){
            var stack=ghost(i);if(stack.isEmpty())continue;
            any=true;
            if(StockList.fluid(stack).equals(name))return mode==0;
        }
        return mode==1||!any&&mode==0;
    }
    @Override protected int pull(ServerLevel w,BlockPos from,Direction side,int max,boolean simulate,TransactionContext parent){
        int face=side.ordinal();
        max=Math.min(max,2*capacity-amount[face]-amount[CENTER]);if(max<=0)return 0;
        var source=Transport.fluids(w,from,side.getOpposite());if(source==null)return 0;
        for(int i=0;i<source.size();i++){
            var r=source.getResource(i);if(r.isEmpty()||!r.isComponentsPatchEmpty())continue;
            var name=Transport.id(r);if(!compatible(name)||!filter(name))continue;
            int n;
            try(var tx=Transaction.open(parent)){
                n=source.extract(i,r,max,tx);if(n==0)continue;
                if(simulate)return n;
                tx.commit();
            }
            int atSide=Math.min(capacity-amount[face],n);
            if(parent==null){
                fluid=name;receive(face,atSide);receive(CENTER,n-atSide);cool[face]=-60;
            }else{
                journal.add(parent,face,name,atSide);
                if(n>atSide)journal.add(parent,CENTER,name,n-atSide);
            }
            return n;
        }
        return 0;
    }
    /** The diamond filter compares fluids contained by the sample, independent of container type. */
    private int priority(Direction d){
        if(iron()&&selected!=d||extractor()&&selected==d)return -1;
        if(material.equals("clay")&&pipe(d)==null)return 100;
        if(!material.equals("diamond"))return 0;
        int start=d.ordinal()*9;boolean any=false;
        for(int i=start;i<start+9;i++){
            String f=StockList.fluid(ghost(i));if(f.isEmpty())continue;
            if(fluid.equals(f))return 12;
            any=true;
        }
        return any?-1:0;
    }
    private void push(ServerLevel w){
        for(int i=0;i<6;i++)if(cool[i]>=0&&amount[i]>0){
            int n=ready(i);if(n==0)continue;
            var d=ALL[i];if(!connected(d)||priority(d)<0)continue;
            int used=Liquids.insert(w,worldPosition.relative(d),d.getOpposite(),fluid,n,false);
            if(used>0){transfer(i,-1,used);cool[i]=60;}
        }
    }
    private void outwards(ServerLevel w){
        int available=ready(CENTER);if(available<=0)return;
        int routes=0,best=-1,all=0;
        for(int i=0;i<6;i++){
            var d=ALL[i];
            if(cool[i]<0||!connected(d)||space(i)==0||Transport.fluids(w,worldPosition.relative(d),d.getOpposite())==null)continue;
            all++;
            int priority=priority(d);if(priority<0||priority<best)continue;
            if(priority>best){best=priority;routes=0;}
            routes|=1<<i;
        }
        if(routes==0)return;
        float portion=(float)Math.min(rate*all,available)/rate/all;
        while(routes!=0&&available>0){
            int n=Integer.bitCount(routes),bits=routes;
            if(n>1)for(int r=w.getRandom().nextInt(n);r>0;r--)bits&=bits-1;
            int i=Integer.numberOfTrailingZeros(bits);
            routes&=~(1<<i);
            int sent=Math.min(available,Math.max(1,(int)(space(i)*portion)));
            if(sent>0){transfer(CENTER,i,sent);available-=sent;cool[i]=60;}
        }
    }
    private void inwards(){
        int left=space(CENTER);if(left<=0)return;
        int count=0;
        for(int i=0;i<6;i++)if(cool[i]<=0&&ready(i)>0)count++;
        if(count==0)return;
        float portion=(float)Math.min(rate*count,capacity-amount[CENTER])/rate/count;
        for(int i=0;i<6&&left>0;i++){
            if(cool[i]>0)continue;
            int n=ready(i);if(n==0)continue;
            int sent=Math.min(left,Math.max(1,(int)(n*portion)));
            transfer(i,material.equals("void")?-1:CENTER,sent);left-=sent;cool[i]=-60;
        }
    }

    private boolean moved;
    @Override protected boolean flow(ServerLevel w){
        moved=false;
        if(!fluid.isEmpty()){
            time=(time+1)%delay;
            int n=0;
            boolean aging=false;
            for(int i=0;i<7;i++){
                aging|=recent[i]!=0||cool[i]!=0;
                int k=7*time+i;
                recent[i]-=pending[k];pending[k]=0;n+=amount[i];
            }
            if(n==0){fluid="";Arrays.fill(cool,0);visual=true;}
            else{
                push(w);outwards(w);inwards();
                for(int i=0;i<7;i++)if(cool[i]!=0){
                    cool[i]-=Integer.signum(cool[i]);if(cool[i]==0)visual=true;
                }
            }
            if(moved)active(w);else if(aging||n==0)changed();
        }
        if(visual&&(w.getGameTime()>=nextSync||!previousFluid.equals(fluid))){
            // Client interpolation arrays double as server-side snapshots. Only the
            // sign of the arm timer is visible. A steady flow need not send a timer.
            boolean delta=!previousFluid.equals(fluid);
            for(int i=0;i<7;i++){
                int dir=direction(i);
                if(last[i]!=amount[i]||target[i]!=dir)delta=true;
                last[i]=amount[i];target[i]=dir;
            }
            if(delta){previousFluid=fluid;sync();nextSync=w.getGameTime()+Settings.updateFactor();}
            visual=false;
        }
        return moved;
    }
    @Override public Component status(){return super.status().copy().append("  "+fluid+" "+total()+" mB  "+rate+" mB/t");}
    @Override public void addDrops(List<ItemStack> drops){
        super.addDrops(drops);
        if(!fluid.isEmpty())Shard.add(drops,fluid,total());
    }
    private void readContents(ValueInput in){
        fluid=in.getStringOr("Liquid","");
        int[] a=in.getIntArray("Amounts").orElseGet(()->new int[0]),dir=in.getIntArray("Dir").orElseGet(()->new int[0]);
        for(int i=0;i<7;i++){
            amount[i]=i<a.length&&!fluid.isEmpty()?Math.clamp(a[i],0,capacity):0;
            cool[i]=i<dir.length?Math.clamp(dir[i],-60,60):0;
        }
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);readContents(in);
        time=Math.floorMod(in.getIntOr("Time",0),delay);
        previousFluid=fluid;System.arraycopy(amount,0,last,0,7);
        for(int i=0;i<7;i++)target[i]=direction(i);
        int[] data=in.getIntArray("Pending").orElseGet(()->new int[0]);
        Arrays.fill(recent,0);
        for(int i=0;i<pending.length;i++){
            int side=i%7;
            pending[i]=i<data.length?Math.clamp(data[i],0,amount[side]-recent[side]):0;
            recent[side]+=pending[i];
        }
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        if(fluid.isEmpty())return;
        out.putString("Liquid",fluid);out.putIntArray("Amounts",amount.clone());out.putIntArray("Dir",cool.clone());
        out.putIntArray("Pending",pending.clone());out.putInt("Time",time);
    }
    @Override protected void writeDisplay(CompoundTag tag,HolderGetter.Provider reg){
        super.writeDisplay(tag,reg);
        if(!fluid.isEmpty()){
            tag.putString("Liquid",fluid);tag.putIntArray("Amounts",amount.clone());tag.putIntArray("Dir",cool.clone());
        }
    }
    @Override public void handleUpdateTag(ValueInput in){
        super.handleUpdateTag(in);
        long now=level!=null?level.getGameTime():0;
        String old=fluid;
        for(int i=0;i<7;i++)last[i]=(int)visible(i,now);
        readContents(in);
        System.arraycopy(amount,0,target,0,7);
        interval=previousTick==0||!old.equals(fluid)?0:Math.clamp(now-previousTick,1,100);
        previousTick=now;
    }
}
