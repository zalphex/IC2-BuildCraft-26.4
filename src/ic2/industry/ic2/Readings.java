package industry.ic2;

import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.level.material.Fluid;

/** The vanilla menu data packet transports signed shorts, even though its accessors return int. */
public final class Readings implements ContainerData {
    public static final int ENERGY=0,CAPACITY=1,BURN=2,FUEL=3,PROGRESS=4,DURATION=5,HEAT=6,TARGET=7,MODE=8,SIGNAL=9,
        RUNNING=10,FACING=11,PRODUCTION=12,CONSUMPTION=13,SENT=14,RECEIVED=15,TIER=16,OUT_TIER=17,POWERED=18,XP=19,
        A=20,B=21,C=22,D=23,E=24,F=25,G=26,H=27,I=28,J=29,K=30,L=31,DETAIL=32,TANK=54;
    private final int[] values;
    public Readings(int cells){values=new int[cells];}
    public int val(int i){return i>=0&&i<values.length?values[i]:0;}
    public boolean flag(int i){return val(i)!=0;}
    public void put(int i,int n){values[i]=n;}
    public void put(int i,boolean b){values[i]=b?1:0;}
    public void putDouble(int i,double n){
        long l=Double.doubleToLongBits(n);
        values[i]=(int)l;values[i+1]=(int)(l>>>32);
    }
    public double decimal(int i){return Double.longBitsToDouble((long)val(i+1)<<32|Integer.toUnsignedLong(val(i)));}
    public void set(int index,int value){
        int shift=(index&1)*16,i=index>>>1;
        if(i>=values.length)return;
        values[i]=(values[i]&~(65535<<shift))|((value&65535)<<shift);
    }
    public int get(int index){return (short)(values[index>>>1]>>>((index&1)*16));}
    public int getCount(){return values.length*2;}
    public Fluid fluid(int index){return BuiltInRegistries.FLUID.byId(val(TANK+index*3));}
    public int amount(int index){return val(TANK+index*3+1);}
    public int capacity(int index){return val(TANK+index*3+2);}
    public int priority(int index){return index>=0&&index<5?val(A+index)-1:-1;}
    public boolean selected(int e){int i=((e>>>4)-4)*9+((e&15)-4);return (val(A+(i>>>5))&(1<<(i&31)))!=0;}
    private void priorities(List<Direction> sides){
        for(int i=0;i<5;i++)put(A+i,i<sides.size()?sides.get(i).ordinal()+1:0);
    }
    void poll(Machine m){
        put(ENERGY,m.energy);put(CAPACITY,m.maxEnergy);put(BURN,m.burn);put(FUEL,m.totalBurn);
        put(PROGRESS,m.progress);put(DURATION,m.duration);put(HEAT,m.heat);put(MODE,m.mode);
        put(RUNNING,m.running());put(FACING,m.facing().ordinal());put(POWERED,m.powered());put(SIGNAL,m.signal);
        int n=TANK;
        for(var t:m.tanks){
            put(n++,t.amount()==0?0:BuiltInRegistries.FLUID.getId(BuiltInRegistries.FLUID.getValue(Identifier.parse(t.fluid()))));
            put(n++,t.amount());put(n++,t.capacity());
        }
        if(m instanceof IndustrialMachine im){
            put(TARGET,im.targetHeat());put(PRODUCTION,im.produced());put(CONSUMPTION,im.consumption());
            put(SENT,im.sent());put(RECEIVED,im.received());put(TIER,im.tier());put(OUT_TIER,im.outputTier());
        }
        switch(m){
            case Reactor r -> {put(A,r.columns());put(B,r.fluidCooled());put(C,r.enabled());put(D,r.hu());put(E,(int)(100*r.euPerTick()));}
            case Steam s -> {put(A,s.pressure());put(B,s.feed());put(C,s.scale());put(D,s.inputHeat());put(E,s.venting());put(F,s.blocked());put(G,s.kinetic());put(H,Balance.SCALE_LIMIT.get());}
            case Rotor r -> {put(A,r.diameter());put(B,r.obstructions());put(C,r.shore());put(D,r.obstructed());put(E,(int)(r.strength()*100));put(F,r.validBiome());}
            case Fabricator f -> {put(A,f.scrap());put(B,f.consumedScrap());}
            case PatternMachine r -> {put(A,r.index());put(B,r.patterns());put(C,r.state().ordinal());putDouble(D,r.cost());putDouble(F,r.processed());}
            case ItemRouter p -> {
                priorities(p.priority());
                if(p.id.equals("sorting_machine")&&p.getLevel() instanceof net.minecraft.server.level.ServerLevel world){
                    int mask=0;
                    for(Direction dir:Mining.SIDES){
                        var pos=p.getBlockPos().relative(dir);
                        if(world.isLoaded(pos)&&Transport.items(world,pos,dir.getOpposite())!=null)mask|=1<<dir.ordinal();
                    }
                    put(G,mask);
                }
            }
            case Miner r -> {
                var pos=r.scanPosition();
                put(A,pos!=null);if(pos!=null){put(B,pos.getX());put(C,pos.getY());put(D,pos.getZ());}
            }
            case FluidRouter p -> {priorities(p.priority());put(F,p.rate());}
            case Trade t -> {put(A,t.stock());put(B,t.trades());put(C,t.infinite());put(D,t.price());put(E,t.paid());put(F,t.wireless());}
            case ChunkLoader l -> {
                put(A,0);put(B,0);put(C,0);
                for(int i=0;i<81;i++)if(l.selected(i%9-4,i/9-4))values[A+(i>>>5)]|=1<<(i&31);
                put(D,l.count());put(E,l.held());
            }
            default -> {}
        }
        m.readings(this);
    }
}
