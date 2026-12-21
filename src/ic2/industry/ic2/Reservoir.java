package industry.ic2;

import java.util.Objects;
import java.util.function.Predicate;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Quantities in mB. All simulations and actual transfers obey the same per-tank filter. */
public final class Reservoir extends net.neoforged.neoforge.transfer.transaction.SnapshotJournal<Reservoir.State> {
    public record State(String fluid,int amount){}
    @Override protected State createSnapshot(){return new State(fluid,amount);}
    @Override protected void revertToSnapshot(State before){fluid=before.fluid;amount=before.amount;}
    @Override protected void onRootCommit(State before){if(amount!=before.amount||!fluid.equals(before.fluid))dirty.run();}
    public final String name;
    public final boolean input,output;
    private final Predicate<String> filter;
    private final Runnable dirty;
    private int size,amount;
    private String fluid="";
    public Reservoir(String name,int size,boolean in,boolean out,Predicate<String> filter,Runnable dirty) {
        this.name=name;this.size=size;this.input=in;this.output=out;this.filter=filter;this.dirty=dirty;
    }
    public int capacity(){return size;}
    public int space(){return size-amount;}
    public String fluid(){return fluid;}
    public int amount(){return amount;}
    public boolean is(String type){return amount>0&&fluid.equals(type);}
    public int available(String type){return is(type)?amount:0;}
    public boolean accepts(String type){return !type.isEmpty() && (amount==0||fluid.equals(type)) && filter.test(type);}
    public int fill(String type,int offered,boolean commit){
        if(offered<=0||!accepts(type))return 0;
        int n=Math.min(space(),offered);
        if(commit&&n>0){fluid=type;amount+=n;if(!isInTransaction())dirty.run();}
        return n;
    }
    public int drain(int requested,boolean commit) {
        int n=Math.clamp(requested,0,amount);
        if(commit&&n>0){amount-=n;if(amount==0)fluid="";if(!isInTransaction())dirty.run();}
        return n;
    }
    public int move(Reservoir target,int limit) {
        if(this==target || amount==0)return 0;
        int n=target.fill(fluid,Math.min(limit,amount),true);
        drain(n,true);
        return n;
    }
    public boolean swapContents(Reservoir other){
        if(amount>other.size||other.amount>size||amount>0&&!other.filter.test(fluid)||other.amount>0&&!filter.test(other.fluid))return false;
        int n=amount;String name=fluid;
        amount=other.amount;fluid=other.fluid;other.amount=n;other.fluid=name;
        dirty.run();other.dirty.run();
        return true;
    }
    public void save(ValueOutput out) {
        if(amount<=0)return;
        var child=out.child(name);child.putInt("quantity",amount);child.putString("type",fluid);
    }
    public void load(ValueInput in){
        var child=in.childOrEmpty(name);
        fluid=child.getStringOr("type","");
        amount=fluid.isEmpty()?0:Math.clamp(child.getIntOr("quantity",0),0,size);
        if(amount==0)fluid="";
    }
}
