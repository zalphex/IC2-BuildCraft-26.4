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

import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.energy.*;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** Heat is expressed in degrees, energy in millionths of MJ and liquid fuel credit in thousandths of a tick. */
public final class Engine extends Powered {
    public enum Kind {REDSTONE, STIRLING, COMBUSTION, CREATIVE, RF, DYNAMO}
    public enum Stage {BLUE,GREEN,YELLOW,RED,OVERHEAT,BLACK}
    static final long MIN_OUTPUT=MJ/3,ERROR_LIMIT=20*(MJ-MIN_OUTPUT);
    public final Kind kind;
    private double temperature=20;
    private float stroke,lastStroke;
    private int phase,penalty,credit;
    private final Refinery.Access recipes=new Refinery.Access();
    private static final com.mojang.serialization.Codec<Map<String,Long>> WASTE=com.mojang.serialization.Codec.unboundedMap(
        com.mojang.serialization.Codec.STRING,com.mojang.serialization.Codec.LONG);
    private Map<String,Long> residues;
    private long prepaidPower,integral,currentOutput,lastSent;
    private String liquid="";
    private boolean pumping,lastPowered,check=true,signalOn;
    private Stage stage=Stage.BLUE;
    private final SimpleEnergyHandler rfStore;
    private static int slots(String name){
        return switch(name){case "stirling_engine"->1;case "rf_engine","mj_dynamo"->4;default->0;};
    }
    Engine(BlockPos pos,BlockState s){
        super(pos,s,slots(Content.id(s)),0);
        kind=switch(id){
            case "stirling_engine"->Kind.STIRLING;
            case "combustion_engine"->Kind.COMBUSTION;
            case "creative_engine"->Kind.CREATIVE;
            case "rf_engine"->Kind.RF;
            case "mj_dynamo"->Kind.DYNAMO;
            default->Kind.REDSTONE;
        };
        limit=switch(kind){
            case REDSTONE->MJ;
            case COMBUSTION,CREATIVE->10000*MJ;
            default->1000*MJ;
        };
        if(kind==Kind.COMBUSTION){
            addTank("fuel",10000,true,false,f->recipes.get(level).fuels.containsKey(f));
            addTank("coolant",10000,true,false,"minecraft:water"::equals);
            addTank("residue",10000,false,true,f->true);
        }
        if(kind==Kind.RF||kind==Kind.DYNAMO)rfStore=new SimpleEnergyHandler(10000,kind==Kind.RF?10000:0,kind==Kind.RF?0:10000){
            @Override protected void onEnergyChanged(int before){changed();}
        };
        else rfStore=null;
        if(kind==Kind.CREATIVE)stage=Stage.BLACK;
    }
    public double temperature(){return temperature;}
    public int penalty(){return penalty;}
    public Stage stage(){return stage;}
    public boolean pumping(){return pumping;}
    public long lastSent(){return lastSent;}
    public long outputRate(){return currentOutput;}
    public int rfAmount(){return rfStore==null?0:rfStore.getAmountAsInt();}
    @Override public Joules receiver(Direction d){return kind==Kind.DYNAMO&&d!=facing()&&Settings.enabled(id)?this:null;}
    @Override public EnergyHandler rf(Direction d){
        return (kind==Kind.RF||kind==Kind.DYNAMO&&d==facing())&&Settings.enabled(id)?rfStore:null;
    }
    @Override public Machine inventoryEndpoint(){return kind==Kind.STIRLING?this:null;}
    @Override public boolean canPlaceItem(int slot,ItemStack s){
        return switch(kind){
            case STIRLING->slot==0&&burnValue(s)>0;
            case RF,DYNAMO->slot>=0&&slot<4&&(s.is(item("iron_gear"))||s.is(item("gold_gear")));
            default->false;
        };
    }
    @Override public int slotLimit(int i){return kind==Kind.STIRLING?64:1;}
    @Override public InteractionResult interact(Player user,InteractionHand hand,BlockHitResult hit){
        var s=user.getItemInHand(hand);
        if(kind==Kind.COMBUSTION&&(s.is(Items.ICE)||s.is(Items.PACKED_ICE))&&tank(1).space()>=1000){
            if(!level.isClientSide()){tank(1).fill("minecraft:water",1000,true);s.consume(1,user);}
            return InteractionResult.SUCCESS;
        }
        return super.interact(user,hand,hit);
    }
    private int chain(){return switch(kind){case REDSTONE->0;case DYNAMO->3;case RF,COMBUSTION->4;default->2;};}
    private BlockPos outputPosition(Direction side){
        var pos=worldPosition;
        for(int i=0;i<=chain();i++){
            pos=pos.relative(side);
            if(!level.isLoaded(pos))return null;
            if(!(level.getBlockEntity(pos) instanceof Engine e))return pos;
            if(kind==Kind.DYNAMO&&e.kind!=kind||kind!=Kind.DYNAMO&&e.kind==Kind.DYNAMO)return pos;
            if(e.kind!=kind||e.facing()!=side)return null;
        }
        return null;
    }
    private Joules target(Direction side){
        var pos=outputPosition(side);
        var target=pos==null?null:Joules.at(level,pos,side.getOpposite());
        if(target==null||!target.fromEngine()||kind==Kind.REDSTONE&&!target.fromRedstone())return null;
        return target;
    }
    private EnergyHandler rfTarget(Direction side){
        var pos=outputPosition(side);
        return pos==null?null:level.getCapability(Capabilities.Energy.BLOCK,pos,side.getOpposite());
    }
    private boolean facesReceiver(Direction d){return kind==Kind.DYNAMO?rfTarget(d)!=null:target(d)!=null;}
    private boolean rotate(Direction d){
        for(int i=0;i<6;i++)if(facesReceiver(d=next(d))){turn(d);return true;}
        return false;
    }
    @Override public void neighbor(Block b){check=true;}
    @Override public void placed(net.minecraft.world.entity.LivingEntity placer,ItemStack stack){
        super.placed(placer,stack);if(!rotate(null))turn(Direction.UP);
    }
    @Override public boolean wrench(Player user,BlockHitResult hit){
        if(kind==Kind.CREATIVE){
            mode=(mode+1)%9;limit=creativePower()*10000;micro=Math.min(limit,micro);changed();sync();
            user.sendOverlayMessage(Component.translatable("legacy.buildcraft.chat.pipe."+(Settings.displayRF()?"rf":"power")+".iron.mode",creativePower()/Settings.displayedUnit()));
            return true;
        }
        if(stage==Stage.OVERHEAT&&Milestones.extra())Milestones.grant(user,"to_much_power");
        return rotate(facing());
    }
    private long creativePower(){return MJ<<mode;}
    public long conversionRate(){
        long n=4*MJ;
        for(int i=0;i<getContainerSize();i++){
            var stack=getItem(i);
            if(stack.is(item("iron_gear")))n+=2*MJ;
            if(stack.is(item("gold_gear")))n+=3*MJ;
        }
        return n;
    }
    private long maxPacket(){
        return switch(kind){
            case REDSTONE->4*MJ;
            case CREATIVE->20*creativePower();
            case STIRLING->100*MJ;
            case COMBUSTION,RF->500*MJ;
            case DYNAMO->1000;
        };
    }
    private Stage stageForHeat(){
        if(kind==Kind.CREATIVE)return Stage.BLACK;
        double f=(temperature-20)/230;
        return f<.25?Stage.BLUE:f<.5?Stage.GREEN:f<.75?Stage.YELLOW:f<.85f?Stage.RED:Stage.OVERHEAT;
    }
    public double speed(){
        if(kind==Kind.CREATIVE)return .01+.07*mode/8;
        if(stage==Stage.OVERHEAT)return 0;
        if(kind!=Kind.REDSTONE&&kind!=Kind.STIRLING)return .04+.01*stage.ordinal();
        double v=switch(stage){case BLUE->.02;case GREEN->.04;case YELLOW->.08;case RED->.12;default->0;};
        return kind==Kind.REDSTONE?v/2:v;
    }
    private void updateHeat(boolean on){
        switch(kind){
            case REDSTONE->temperature=Math.max(20,temperature-.2f);
            case STIRLING,CREATIVE->temperature=20+230.0*micro/limit;
            case COMBUSTION->{
                double target=Math.min(temperature,100);
                if(temperature>20&&(!on||penalty>0)){temperature-=.05;target=20;}
                if(temperature>target&&tank(1).amount()>0)temperature-=tank(1).drain(40,true)*.0023f;
                if(temperature<=20&&penalty>0)penalty--;
                temperature=Math.max(20,temperature);
            }
            case RF,DYNAMO->temperature=Math.max(20,temperature-.01);
        }
        stage=stageForHeat();
    }
    private void produce(boolean on,ServerLevel world){
        if(!on&&kind!=Kind.CREATIVE&&kind!=Kind.DYNAMO)micro=Math.max(0,micro-1);
        switch(kind){
            case REDSTONE->{
                micro=on?limit:0;
                if(on&&world.getGameTime()%16==0&&(temperature-20)/230<.8)temperature+=4;
                currentOutput=on?MJ/20:0;
            }
            case STIRLING->{
                if(burn>0){
                    burn--;
                    if(stage!=Stage.OVERHEAT){
                        long error=3*limit/8-micro;
                        integral=Math.clamp(integral+error,-ERROR_LIMIT,ERROR_LIMIT);
                        currentOutput=Math.clamp(error+integral/20,MIN_OUTPUT,MJ);
                        micro=Math.min(limit,micro+currentOutput);
                    }
                }
            }
            case CREATIVE->{
                currentOutput=on?creativePower():0;
                micro=on?Math.min(limit,micro+currentOutput):0;
            }
            default->{}
        }
    }
    private void combust(boolean on){
        if(penalty>0)return;
        if(!on){
            if(lastPowered){lastPowered=false;penalty=10;}
            return;
        }
        // A reload cannot change the joules already purchased by the last mB.
        if(credit>0&&prepaidPower==0){
            var old=recipes.get(level).fuels.get(liquid);
            if(old==null){credit=0;return;}
            prepaidPower=old.power();
        }
        if(credit<=0){
            var fuel=recipes.get(level).fuels.get(tank(0).fluid());
            if(fuel==null)return;
            int units=1+(-credit)/fuel.ticks();
            if(tank(0).amount()<units)return;
            tank(0).drain(units,true);
            liquid=fuel.fluid();prepaidPower=fuel.power();
            credit+=units*fuel.ticks();
            if(fuel.residue()>0){
                if(residues==null)residues=new LinkedHashMap<>();
                residues.merge(fuel.waste(),(long)units*fuel.residue(),Long::sum);
                dischargeResidue();
            }
        }
        lastPowered=true;
        credit-=1000;
        currentOutput=prepaidPower;
        micro=Math.min(micro+currentOutput,limit);
        temperature+=currentOutput*.0023/MJ;
    }
    private void dischargeResidue(){
        if(residues==null||residues.isEmpty()||tank(2).space()==0)return;
        var it=residues.entrySet().iterator();
        while(it.hasNext()){
            var pending=it.next();
            long amount=pending.getValue();
            if(amount<1000)continue;
            int moved=tank(2).fill(pending.getKey(),Math.clamp(amount/1000,0,Integer.MAX_VALUE),true);
            if(moved>0){
                amount-=1000L*moved;
                if(amount==0)it.remove();else pending.setValue(amount);
                return;
            }
        }
    }
    private void convert(){
        long RF_VALUE=Settings.microPerRF();
        int rate=(int)(conversionRate()/RF_VALUE);
        if(kind==Kind.RF){
            int n=Math.min(rfAmount(),rate);
            if(n<=0||micro+n*RF_VALUE>=limit)return;
            currentOutput=n*RF_VALUE;micro+=currentOutput;rfStore.set(rfAmount()-n);
        }else{
            int n=Math.min((int)(micro/RF_VALUE),rate);
            if(n<=0||rfAmount()+n>=10000)return;
            currentOutput=n;micro-=RF_VALUE*n;rfStore.set(rfAmount()+n);
        }
        temperature=Math.min(200,temperature+.06);
    }
    private void push(Joules target){
        long n=Math.min(Math.min(micro,maxPacket()),target.demand());
        if(n>0){
            lastSent=Math.clamp(target.accept(n,false),0L,n);
            micro-=lastSent;
        }
    }
    private void pushRf(EnergyHandler target){
        if(target==null||rfAmount()<1)return;
        try(var tx=Transaction.open(null)){
            int n=target.insert(Math.min(1000,rfAmount()),tx);
            if(n<=0)return;
            rfStore.extract(n,tx);tx.commit();lastSent=n;
        }
    }
    @Override protected boolean work(ServerLevel world){
        if(!Settings.enabled(id))return false;
        if(residues!=null&&tank(2).amount()==0)dischargeResidue();
        // Vanilla neighbour notices wake a cold engine immediately. Periodic
        // rechecks are staggered and also cover neighbours loaded silently.
        boolean refresh=check||((world.getGameTime()+worldPosition.hashCode())&31)==0;
        if(refresh){
            check=false;
            if(!facesReceiver(facing()))rotate(facing());
        }
        if(refresh||signalOn)signalOn=powered();
        boolean on=signalOn,wasPumping=pumping;
        if(!on&&!pumping&&phase==0&&micro==0&&burn==0&&temperature==20&&penalty==0&&!lastPowered
            &&kind!=Kind.DYNAMO&&currentOutput==0&&lastSent==0)return false;
        long before=micro;int oldBurn=burn;double temp=temperature;Stage old=stage;
        boolean overheat=stageForHeat()==Stage.OVERHEAT;
        currentOutput=lastSent=0;
        if(!on){
            if(kind==Kind.DYNAMO)rfStore.set(Math.max(0,rfAmount()-1));
            else micro=Math.max(0,micro-MJ);
        }
        updateHeat(on);
        produce(on,world);
        boolean enabled=on&&penalty==0;
        Joules sink=kind==Kind.DYNAMO?null:target(facing());
        EnergyHandler sinkRf=kind==Kind.DYNAMO?rfTarget(facing()):null;
        boolean pulsed=sink!=null&&sink.fromRedstone();
        if(phase!=0){
            stroke=(float)(stroke+speed());
            if(stroke>.5f&&phase==1){
                phase=2;if(pulsed)push(sink);
            }else if(stroke>=1){phase=0;stroke=0;}
        }else{
            pumping=enabled&&(sink!=null&&micro>0&&sink.demand()>0||sinkRf!=null&&rfAmount()>0&&sinkRf.getAmountAsLong()<sinkRf.getCapacityAsLong());
            if(pumping)phase=1;
        }
        if(!pulsed&&enabled){
            if(sink!=null)push(sink);
            if(sinkRf!=null)pushRf(sinkRf);
        }
        if(!overheat)switch(kind){
            case STIRLING->{if(burn==0&&on){
                boolean lava=getItem(0).is(Items.LAVA_BUCKET);
                burn=totalBurn=consumeFuel(0,true);
                if(lava&&burn>0&&Milestones.extra())Milestones.grant(this,"lava_power");
            }}
            case COMBUSTION->combust(on);
            case RF,DYNAMO->{if(on)convert();}
            default->{}
        }
        heat=(int)temperature;
        if(stage!=old||wasPumping!=pumping)sync();
        if(temp!=temperature||micro!=before||pumping||wasPumping!=pumping)changed();
        boolean operating=lastSent>0||burn>0||oldBurn>0||kind==Kind.COMBUSTION&&currentOutput>0
                ||(kind==Kind.RF||kind==Kind.DYNAMO)&&currentOutput>0
                ||enabled&&(kind==Kind.REDSTONE||kind==Kind.CREATIVE)&&(pumping||sink!=null&&micro>before);
        if(operating)active(world);
        if(kind==Kind.REDSTONE&&pumping)Milestones.grant(this,"free_power");
        if(enabled&&operating&&(kind==Kind.STIRLING||kind==Kind.COMBUSTION)&&Milestones.extra())Milestones.grant(this,"powering_up");
        return operating;
    }
    public void clientTick(){
        lastStroke=stroke;
        if(pumping){
            stroke=(float)(stroke+speed());
            if(stroke>=1)stroke=0;
        }else stroke=Math.max(0,stroke-.01f);
    }
    public float stroke(float partial){
        float to=lastStroke>.5&&stroke<.5?stroke+1:stroke;
        return (lastStroke+(to-lastStroke)*partial)%1;
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        if(kind==Kind.CREATIVE){
            mode=Math.clamp(mode,0,8);limit=creativePower()*10000;
            micro=Math.clamp(in.getLongOr("StoredMJ",0),0L,limit);
        }
        temperature=Math.clamp(in.getDoubleOr("Temp",20),20,500);
        phase=Math.clamp(in.getIntOr("Phase",0),0,2);stroke=in.getFloatOr("Stroke",0);
        integral=in.getLongOr("Integral",0);
        penalty=Math.clamp(in.getIntOr("Penalty",0),0,10);lastPowered=in.getBooleanOr("WasOn",false);
        if(kind==Kind.COMBUSTION){
            credit=Math.max(-999,in.getIntOr("Credit",0));
            liquid=in.getStringOr("FuelId","");
            prepaidPower=Math.clamp(in.getLongOr("PaidRate",0),0L,100000*MJ);
            residues=in.read("Residues",WASTE).map(LinkedHashMap::new).orElse(null);
            long previous=in.getLongOr("Residue",0);
            if(previous>0){
                if(residues==null)residues=new LinkedHashMap<>();
                residues.put("buildcraft:oil_residue",previous);
            }
        }
        if(rfStore!=null)rfStore.set(Math.clamp(in.getIntOr("RF",0),0,10000));
        stage=stageForHeat();pumping=in.getBooleanOr("Pump",false);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        out.putDouble("Temp",temperature);out.putInt("Phase",phase);out.putFloat("Stroke",stroke);out.putBoolean("Pump",pumping);
        out.putLong("Integral",integral);out.putInt("Penalty",penalty);out.putBoolean("WasOn",lastPowered);
        if(kind==Kind.COMBUSTION){
            if(residues!=null&&!residues.isEmpty())out.store("Residues",WASTE,residues);
            out.putInt("Credit",credit);out.putString("FuelId",liquid);out.putLong("PaidRate",prepaidPower);
        }
        if(rfStore!=null)out.putInt("RF",rfAmount());
    }
    @Override protected void writeDisplay(CompoundTag tag,HolderGetter.Provider registries){
        tag.putFloat("Stroke",stroke);tag.putBoolean("Pump",pumping);tag.putInt("Stage",stage.ordinal());tag.putInt("Speed",mode);
    }
    @Override public void handleUpdateTag(ValueInput in){
        lastStroke=stroke=in.getFloatOr("Stroke",0);pumping=in.getBooleanOr("Pump",false);
        stage=Stage.values()[Math.clamp(in.getIntOr("Stage",0),0,5)];mode=Math.clamp(in.getIntOr("Speed",0),0,8);
    }
    @Override public void readings(Readings data){
        super.readings(data);
        data.putDouble(Readings.A,temperature);data.putDouble(Readings.C,currentOutput/(double)(kind==Kind.DYNAMO?1:MJ));
        data.put(Readings.E,stage.ordinal());data.put(Readings.F,penalty);data.put(Readings.G,rfAmount());
        data.putDouble(Readings.H,conversionRate()/(double)MJ);data.putDouble(Readings.J,lastSent/(double)(kind==Kind.DYNAMO?1:MJ));
    }
}
