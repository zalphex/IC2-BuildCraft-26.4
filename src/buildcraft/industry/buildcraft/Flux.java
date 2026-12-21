package industry.buildcraft;

import net.minecraft.core.Direction;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.*;

/** The optional MJ/NeoForge energy bridge. One integral RF always corresponds
 * to exactly one configured quantum of micro-MJ, including in child transfers. */
final class Flux implements EnergyHandler {
    /** All faces refer to the same MJ store, so they must also take one
     * snapshot per transaction depth regardless of modification order. */
    static final class Battery extends SnapshotJournal<Long>{
        final Station owner;
        Battery(Station owner){this.owner=owner;}
        void add(long quantity,TransactionContext tx){updateSnapshots(tx);owner.micro+=quantity;}
        @Override protected Long createSnapshot(){return owner.micro;}
        @Override protected void revertToSnapshot(Long value){owner.micro=value;}
        @Override protected void onRootCommit(Long before){owner.changed();}
    }
    private final Station owner;
    private final Direction side;
    private final Battery battery;
    Flux(Battery battery,Direction side){this.owner=battery.owner;this.battery=battery;this.side=side;}
    private boolean open(){
        return !owner.isRemoved()&&Settings.bridge()&&owner.receiver(side)==owner;
    }
    @Override public long getAmountAsLong(){return open()?owner.micro/Settings.microPerRF():0;}
    @Override public long getCapacityAsLong(){
        return !open()?0:(owner.limit>0?owner.limit:512*Station.MJ)/Settings.microPerRF();
    }
    @Override public int extract(int n,TransactionContext tx){return 0;}
    @Override public int insert(int n,TransactionContext tx){
        if(n<=0||!open())return 0;
        long quantum=Settings.microPerRF();
        if(owner instanceof ResourceDuct pipe&&!(pipe instanceof Stripes))
            return pipe.paidExtraction(n,quantum,tx);
        int allowed=Math.clamp((owner.limit-owner.micro)/quantum,0,n);
        if(allowed==0)return 0;
        battery.add(allowed*quantum,tx);
        return allowed;
    }
    /** An MJ engine or transport pipe feeding a receiver that only offers FE. */
    record Sink(EnergyHandler storage) implements Joules {
        @Override public long demand(){
            long room=storage.getCapacityAsLong()-storage.getAmountAsLong();
            long quantum=Settings.microPerRF();
            return Math.clamp(room,0L,Integer.MAX_VALUE)*quantum;
        }
        @Override public long accept(long offered,boolean simulate){
            long quantum=Settings.microPerRF();
            if(offered<quantum)return 0;
            int units=(int)Math.min(Integer.MAX_VALUE,offered/quantum);
            try(var tx=Transaction.openRoot()){
                int received=storage.insert(units,tx);
                if(received<1||received>units)return 0;
                if(!simulate)tx.commit();
                return received*quantum;
            }
        }
    }
}
