package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import static industry.ic2.Stacks.*;

public final class PatternMachine extends IndustrialMachine {
    public enum State { IDLE,SCANNING,COMPLETED,FAILED,NO_STORAGE,NO_ENERGY,TRANSFER_ERROR,ALREADY_RECORDED }
    private final boolean scanner,replicator;
    private static final int[] DISK={SECOND},SCAN={INPUT,SECOND},REPLICATE={FLUID,EMPTY,OUT};
    private final List<ItemStack> library=new ArrayList<>();
    private ItemStack current=ItemStack.EMPTY,pattern=ItemStack.EMPTY;
    private int index,total;
    private double price,processed,reserve,spentFraction;
    private State state=State.IDLE;
    private boolean refresh=true;

    PatternMachine(BlockEntityType<Machine> type,BlockPos pos,BlockState block){
        super(type,pos,block);
        scanner=id.equals("scanner_machine");replicator=id.equals("replicator");
        if(scanner){duration=3300;demand=256;}
    }
    @Override public void adjustDrop(ItemStack result,boolean wrench){
        if(!library.isEmpty())Stacks.update(result,t->t.store("ic2_patterns",com.mojang.serialization.Codec.STRING.listOf(),
            library.stream().map(MatterIndex::key).toList()));
    }
    @Override public void placed(net.minecraft.world.entity.LivingEntity user,ItemStack item){
        if(scanner||replicator)return;
        for(var name:Stacks.data(item).read("ic2_patterns",com.mojang.serialization.Codec.STRING.listOf()).orElse(List.of())){
            try{record(Stacks.of(name));}catch(IllegalArgumentException ex){/* A removed mod may own this entry. */}
        }
    }
    public State state(){return state;}
    public int index(){return index;}
    public int patterns(){return total;}
    public ItemStack pattern(){return pattern;}
    public double cost(){return price;}
    public double processed(){return processed;}
    public double remainder(){return reserve;}
    @Override public int[] getSlotsForFace(Direction side){return scanner?SCAN:replicator?REPLICATE:DISK;}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack s,Direction face){
        return replicator?slot==OUT||slot==EMPTY:slot==SECOND;
    }
    @Override public int slotLimit(int slot){return slot==SECOND?1:super.slotLimit(slot);}
    @Override public boolean canPlaceItem(int slot,ItemStack s){
        if(!replicator&&slot==SECOND)return s.is(ic("crystal_memory"));
        if(slot==INPUT&&scanner)return !(level instanceof ServerLevel server)||!MatterIndex.get(server).pattern(s).isEmpty();
        if(replicator&&slot==FLUID)return Vessels.contains(s,"ic2:uu_matter"::equals);
        return slot>=UPGRADE&&super.canPlaceItem(slot,s);
    }
    private PatternMachine storage(){
        if(level==null)return null;
        for(var d:Mining.SIDES){
            var p=worldPosition.relative(d);
            if(level.isLoaded(p)&&level.getBlockEntity(p) instanceof PatternMachine m&&m.id.equals("pattern_storage"))return m;
        }
        return null;
    }
    private boolean has(ItemStack sample){
        for(var item:library)if(Upgrade.same(item,sample))return true;
        return false;
    }
    public boolean record(ItemStack sample){
        if(scanner||replicator||sample.isEmpty()||!(level instanceof ServerLevel server))return false;
        var canonical=MatterIndex.get(server).pattern(sample);
        if(canonical.isEmpty()||has(canonical))return false;
        library.add(canonical);
        select(this);setChanged();return true;
    }
    public static ItemStack disk(ItemStack memory){
        return memory.is(ic("crystal_memory"))?Upgrade.patterns(memory,1).getFirst():ItemStack.EMPTY;
    }
    private boolean writeDisk(){
        var s=getItem(SECOND);
        if(pattern.isEmpty()||!s.is(ic("crystal_memory")))return false;
        Upgrade.patterns(s,List.of(pattern.copyWithCount(1)));
        // Visual hint for a remote client. The server always prices the actual pattern.
        if(level instanceof ServerLevel world){
            double buckets=MatterIndex.get(world).buckets(pattern);
            Stacks.update(s,t->{
                if(Double.isFinite(buckets)&&buckets>=0)t.putDouble("ic2_uu_buckets",buckets);
                else t.remove("ic2_uu_buckets");
            });
        }
        setChanged();return true;
    }
    private void select(PatternMachine storage){
        if(!(level instanceof ServerLevel world))return;
        refresh=false;
        total=storage==null?0:storage.library.size();
        if(index<0||index>=total)index=0;
        var next=total>0?storage.library.get(index):ItemStack.EMPTY;
        if(!ItemStack.isSameItemSameComponents(pattern,next)||next.isEmpty()){
            processed=0;mode=0;
        }
        pattern=next.copy();
        price=pattern.isEmpty()?0:MatterIndex.get(world).buckets(pattern);
        if(!Double.isFinite(price)){price=0;pattern=ItemStack.EMPTY;mode=0;}
    }
    private void reset(State next){
        state=next;current=ItemStack.EMPTY;pattern=ItemStack.EMPTY;progress=0;price=0;
    }
    private boolean scan(ServerLevel world) {
        if(progress>=duration)return false;
        var s=getItem(INPUT);
        if(s.isEmpty()||!current.isEmpty()&&!Upgrade.same(current,s)){reset(State.IDLE);return false;}
        var neighbor=storage();var memory=getItem(SECOND);
        if(neighbor==null&&memory.isEmpty()){reset(State.NO_STORAGE);return false;}
        if(energy<demand){state=State.NO_ENERGY;return false;}
        if(current.isEmpty()){
            current=s.copyWithCount(1);pattern=MatterIndex.get(world).pattern(current);
            if(!pattern.isEmpty())price=MatterIndex.get(world).buckets(pattern);
        }
        if(pattern.isEmpty()){state=State.FAILED;return false;}
        if(!memory.isEmpty()&&Upgrade.same(disk(memory),pattern)||neighbor!=null&&neighbor.has(pattern)){
            reset(State.ALREADY_RECORDED);return false;
        }
        state=State.SCANNING;useEnergy(demand);
        if(++progress==duration){state=State.COMPLETED;s.shrink(1);setChanged();}
        return true;
    }
    private boolean replicate(ServerLevel world){
        if(loadTank(FLUID,EMPTY,0))active(world);
        if(refresh||mode==0&&(cursor++&15)==0)select(storage());
        if(mode==0||pattern.isEmpty())return false;
        double exactEnergy=512*Math.pow(1.6,overclockers);
        if(energy<exactEnergy||!output(OUT,1,List.of(pattern),false))return false;
        double unit=0.0001/Math.pow(.7,overclockers);
        double n=Math.min(price-processed,unit);
        if(n<0||!Double.isFinite(n))return false;
        int drain=(int)Math.max(0,Math.ceil((n-reserve)*1000-1E-12));
        if(tank(0).available("ic2:uu_matter")<drain)return false;
        tank(0).drain(drain,true);
        reserve=Math.max(0,reserve+drain*.001-n);
        spentFraction+=exactEnergy;
        int eu=(int)spentFraction;spentFraction-=eu;useEnergy(eu);
        demand=(int)Math.ceil(exactEnergy);
        processed+=n;duration=(int)Math.ceil(price/unit);progress=(int)Math.floor(processed/unit);
        if(processed+1E-14>=price) {
            output(OUT,1,List.of(pattern),true);processed=0;progress=0;
            if(mode==1)mode=0;else select(storage());
        }
        return true;
    }
    @Override boolean perform(ServerLevel server){
        if(scanner)return scan(server);
        if(replicator)return replicate(server);
        if(refresh)select(this);
        return false;
    }
    @Override public void action(int event,Player p){
        if(scanner){
            if(event==0)reset(State.IDLE);
            else if(event==1&&progress>=duration){
                var storage=storage();
                if(writeDisk()||storage!=null&&storage.record(pattern))reset(State.IDLE);
                else state=State.TRANSFER_ERROR;
            }
        }else{
            var storage=replicator?storage():this;
            if((event==0||event==1)&&mode==0&&storage!=null&&!storage.library.isEmpty()){
                index=Math.floorMod(index+(event==0?-1:1),storage.library.size());select(storage);
            }else if(!replicator){
                if(event==2)writeDisk();
                if(event==3)record(disk(getItem(SECOND)));
            }else if(event==3){
                processed=0;mode=0;progress=0;
            }else if(event==4||event==5){
                select(storage);
                if(!pattern.isEmpty())mode=event-3;
            }
        }
        setChanged();
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        current=in.read("Current",ItemStack.CODEC).orElse(ItemStack.EMPTY);
        pattern=in.read("Pattern",ItemStack.CODEC).orElse(ItemStack.EMPTY);
        library.clear();in.listOrEmpty("Library",ItemStack.CODEC).forEach(library::add);
        total=library.size();index=in.getIntOr("Index",0);
        price=in.getDoubleOr("Price",0);processed=in.getDoubleOr("Processed",0);reserve=in.getDoubleOr("UuRemainder",0);
        spentFraction=in.getDoubleOr("EnergyFraction",0);
        state=State.values()[Math.clamp(in.getIntOr("ScannerState",0),0,State.values().length-1)];
        refresh=true;
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        if(!current.isEmpty())out.store("Current",ItemStack.CODEC,current);
        if(!pattern.isEmpty())out.store("Pattern",ItemStack.CODEC,pattern);
        if(!library.isEmpty()){var list=out.list("Library",ItemStack.CODEC);library.forEach(list::add);}
        out.putInt("Index",index);out.putInt("ScannerState",state.ordinal());
        out.putDouble("Price",price);out.putDouble("Processed",processed);out.putDouble("UuRemainder",reserve);
        out.putDouble("EnergyFraction",spentFraction);
    }
}
