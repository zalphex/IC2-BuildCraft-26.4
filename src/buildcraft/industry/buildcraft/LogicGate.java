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


import net.minecraft.util.ProblemReporter;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** Consecutive rows can be joined. Every action of a group is driven by the same AND or OR result. */
public final class LogicGate {
    public enum Test {
        NONE,TRUE,REDSTONE_ON,REDSTONE_OFF,WIRE_ON,WIRE_OFF,
        ITEMS_TRAVERSING,FLUID_TRAVERSING,POWER_REQUESTED,
        LIGHT_HIGH,LIGHT_LOW,TIMER_5,TIMER_10,TIMER_15,
        MACHINE_ACTIVE,MACHINE_IDLE,ENERGY_LOW,ENERGY_HIGH,ENGINE_STAGE,
        INVENTORY_EMPTY,INVENTORY_CONTAINS,INVENTORY_SPACE,INVENTORY_FULL,INVENTORY_25,INVENTORY_50,INVENTORY_75,
        FLUID_EMPTY,FLUID_CONTAINS,FLUID_SPACE,FLUID_FULL,FLUID_25,FLUID_50,FLUID_75;
        public boolean sample(){return this==ITEMS_TRAVERSING||ordinal()>=INVENTORY_EMPTY.ordinal();}
        public boolean wire(){return this==WIRE_ON||this==WIRE_OFF;}
        public boolean sided(){return this==LIGHT_LOW||this==LIGHT_HIGH||ordinal()>=MACHINE_ACTIVE.ordinal();}
    }
    public enum Action {
        NONE,REDSTONE,SIGNAL,DIRECTION,DYE,PRESET,POWER_LIMIT,PULSE,SINGLE_PULSE,MACHINE_OFF,MACHINE_ON,MACHINE_LOOP,PATTERN;
        public boolean sided(){return this==DIRECTION||ordinal()>=PULSE.ordinal();}
    }
    public record Variant(boolean and,int slots,int tests,int actions){
        public static Variant of(String id){
            int slots=id.startsWith("gold_")?8:id.startsWith("nether_brick_")?4:id.startsWith("iron_")?2:1;
            boolean diamond=id.endsWith("_diamond_gate"),quartz=id.endsWith("_quartz_gate"),lapis=id.endsWith("_lapis_gate");
            return new Variant(!id.contains("_or_"),diamond||quartz?slots/2:slots,diamond?3:quartz||lapis?1:0,diamond?3:quartz?1:0);
        }
    }
    public static final class Row {
        public Test test=Test.NONE;
        public Action action=Action.NONE;
        public Direction from=Direction.DOWN,to=Direction.DOWN;
        public int testValue,actionValue;
        public boolean inputSide,outputSide;
        public ItemStack sample=ItemStack.EMPTY;
        public final int[] requirements={-1,-1,-1},signals={-1,-1,-1};
        public Row when(Test type,Direction d,int value){test=type;from=d;testValue=value;return this;}
        public Row then(Action type,Direction d,int value){action=type;to=d;actionValue=value;return this;}
        public void save(ValueOutput v){
            v.putString("Trigger",test.name());v.putString("Action",action.name());
            v.putInt("From",from.ordinal());v.putInt("To",to.ordinal());v.putInt("T",testValue);v.putInt("A",actionValue);
            v.putBoolean("InputSide",inputSide);v.putBoolean("OutputSide",outputSide);
            if(!sample.isEmpty())v.store("Filter",ItemStack.CODEC,sample);
            v.putIntArray("Requires",requirements.clone());v.putIntArray("Signals",signals.clone());
        }
        public void load(ValueInput v){
            try{test=Test.valueOf(v.getStringOr("Trigger","NONE"));}catch(IllegalArgumentException ex){test=Test.NONE;}
            try{action=Action.valueOf(v.getStringOr("Action","NONE"));}catch(IllegalArgumentException ex){action=Action.NONE;}
            from=Duct.ALL[Math.clamp(v.getIntOr("From",0),0,5)];to=Duct.ALL[Math.clamp(v.getIntOr("To",0),0,5)];
            testValue=v.getIntOr("T",0)&15;actionValue=action==Action.PATTERN?Math.clamp(v.getIntOr("A",0),0,18):v.getIntOr("A",0)&15;
            inputSide=v.getBooleanOr("InputSide",false);outputSide=v.getBooleanOr("OutputSide",false);
            sample=v.read("Filter",ItemStack.CODEC).orElse(ItemStack.EMPTY);
            var in=v.getIntArray("Requires").orElseGet(()->new int[0]);var out=v.getIntArray("Signals").orElseGet(()->new int[0]);
            for(int i=0;i<3;i++){
                requirements[i]=i<in.length?Math.clamp(in[i],-1,31):-1;
                signals[i]=i<out.length?Math.clamp(out[i],-1,15):-1;
            }
        }
    }
    public final Duct parent;
    public final Direction side;
    public final String itemId;
    public final Variant variant;
    private final Row[] rows;
    private int joins,triggers,actions;
    private boolean lit;
    LogicGate(Duct pipe,Direction side,String id){
        this.parent=pipe;this.side=side;this.itemId=id;variant=Variant.of(id);
        rows=new Row[variant.slots];Arrays.setAll(rows,i->new Row());
    }
    public boolean active(){return lit;}
    public boolean triggered(int i){return (triggers&1<<i)!=0;}
    public boolean executing(int i){return (actions&1<<i)!=0;}
    public int joins(){return joins;}
    public void connect(int i,boolean join){
        if(i<0||i>=rows.length-1)return;
        joins=join?joins|1<<i:joins&~(1<<i);parent.changed();
    }
    public Row row(int i){return rows[i];}
    private Station external(ServerLevel w,Direction side){
        var p=parent.getBlockPos().relative(side);
        return w.isLoaded(p)&&w.getBlockEntity(p) instanceof Station s?s:null;
    }
    private boolean test(ServerLevel w,Row r){
        var mount=parent.fittings();var here=parent.getBlockPos();var p=here.relative(r.from);
        boolean params=variant.tests>0;
        var sample=params?r.sample:ItemStack.EMPTY;
        return switch(r.test){
            case NONE->false;
            case TRUE->true;
            case REDSTONE_ON,REDSTONE_OFF->{
                int power=params&&r.inputSide?w.getSignal(here.relative(side),side):w.getBestNeighborSignal(here);
                yield (power>0)==(r.test==Test.REDSTONE_ON);
            }
            case WIRE_ON,WIRE_OFF->{
                boolean ok=mount.color(r.testValue,true)==(r.test==Test.WIRE_ON);
                for(int i=0;i<variant.tests&&ok;i++){
                    int key=r.requirements[i];
                    if(key>=0)ok=mount.color(key&15,true)==(key<16);
                }
                yield ok;
            }
            case ITEMS_TRAVERSING->parent instanceof ItemDuct d&&d.contains(sample);
            case FLUID_TRAVERSING->parent instanceof FluidDuct d&&d.total()>0;
            case POWER_REQUESTED->parent instanceof PowerDuct d&&d.requested(null)>0;
            case LIGHT_HIGH,LIGHT_LOW->mount.has(r.from,"light_sensor")&&w.isLoaded(p)&&(w.getMaxLocalRawBrightness(p)>=8)==(r.test==Test.LIGHT_HIGH);
            case TIMER_5,TIMER_10,TIMER_15->mount.has("timer")&&w.getGameTime()%(100*(r.test.ordinal()-Test.TIMER_5.ordinal()+1))==0;
            case MACHINE_ACTIVE,MACHINE_IDLE->{
                var device=external(w,r.from);
                yield device!=null&&device.hasWork()!=null&&device.hasWork()==(r.test==Test.MACHINE_ACTIVE);
            }
            case ENERGY_LOW,ENERGY_HIGH->{
                var device=external(w,r.from);
                yield device instanceof Powered&&device.limit()>0&&(r.test==Test.ENERGY_HIGH?
                    device.micro()>.95*device.limit():device.micro()<.05*device.limit());
            }
            case ENGINE_STAGE->external(w,r.from) instanceof Engine e&&e.stage().ordinal()==r.testValue;
            default->r.test.ordinal()>=Test.FLUID_EMPTY.ordinal()?liquid(w,p,r,sample):inventory(w,p,r,sample);
        };
    }
    private boolean inventory(ServerLevel w,BlockPos p,Row r,ItemStack sample){
        var inv=Transport.items(w,p,r.from.getOpposite());
        if(inv==null||inv.size()==0)return false;
        long count=0,max=0;
        boolean any=false,space=false,list=sample.is(item("list")),filter=!sample.isEmpty();
        int mode=r.test.ordinal()-Test.INVENTORY_EMPTY.ordinal();
        var input=filter?ItemResource.of(sample):ItemResource.EMPTY;
        for(int i=0;i<inv.size();i++){
            var item=inv.getResource(i);long n=inv.getAmountAsLong(i);
            boolean empty=item.isEmpty()||n==0;
            boolean match=!empty&&(!filter||(list?StockList.matches(sample,item.toStack()):input.equals(item)));
            if(match){any=true;count+=n;}
            if(mode<=1&&any)break;
            if(mode<=1)continue;
            if(!empty){
                if(!match)continue;
                int limit=(int)Math.min(inv.getCapacityAsLong(i,item),item.toStack().getMaxStackSize());max+=limit;
                if(n>=limit||!filter)continue;
            }
            if(empty&&!filter){max+=inv.getCapacityAsLong(i,ItemResource.EMPTY);space=true;continue;}
            if(list){
                if(empty&&external(w,r.from) instanceof AutoBench.Buffer buffer&&StockList.matches(sample,buffer.ghost(i)))
                    max+=Math.min(inv.getCapacityAsLong(i,ItemResource.of(buffer.ghost(i))),buffer.ghost(i).getMaxStackSize());
                space=true;continue;
            }
            if(filter){
                int qty=mode>=4?sample.getMaxStackSize():sample.getCount();
                try(var tx=Transaction.open(null)){
                    int inserted=inv.insert(i,input,qty,tx);
                    if(empty)max+=inserted;
                    if(inserted==qty)space=true;
                }
            }
        }
        return switch(mode){
            case 0->!any;case 1->any;case 2->space;case 3->!space;
            default->max>0&&count/(double)max<(mode-3)*.25;
        };
    }
    private boolean liquid(ServerLevel w,BlockPos pos,Row r,ItemStack sample){
        var inv=Transport.fluids(w,pos,r.from.getOpposite());if(inv==null||inv.size()==0)return false;
        var desired=Transport.fluid(StockList.fluid(sample));
        int mode=r.test.ordinal()-Test.FLUID_EMPTY.ordinal();
        boolean space=false,contains=false;
        for(int i=0;i<inv.size();i++){
            var liquid=inv.getResource(i);
            long n=inv.getAmountAsLong(i),cap=inv.getCapacityAsLong(i,liquid.isEmpty()?desired:liquid);
            boolean empty=liquid.isEmpty()||n==0;
            if(mode==0){
                if(!empty)try(var tx=Transaction.open(null)){if(inv.extract(i,liquid,1,tx)>0)return false;}
                continue;
            }
            if(!empty&&(desired.isEmpty()||liquid.equals(desired)))contains=true;
            if(mode>1){
                boolean fits=empty||n<cap;
                if(!desired.isEmpty())try(var tx=Transaction.open(null)){fits=inv.insert(i,desired,1,tx)>0;}
                space|=fits;
                if(mode>=4){
                    if(empty)return fits;
                    if(desired.isEmpty()||desired.equals(liquid))return cap>0&&n/(double)cap<(mode-3)*.25;
                }
            }
        }
        return switch(mode){case 0->true;case 1->contains;case 2->space;case 3->!space;default->false;};
    }

    private int execute(ServerLevel w,Row r){
        switch(r.action){
            case REDSTONE->parent.fittings().output(variant.actions>0&&r.outputSide?side:null,15);
            case SIGNAL->{
                int mask=1<<r.actionValue;
                for(int i=0;i<variant.actions;i++)if(r.signals[i]>=0)mask|=1<<r.signals[i];
                return mask;
            }
            case DIRECTION->parent.select(r.to);
            case DYE->parent.setDye(r.actionValue);
            case PRESET->{if(parent instanceof ItemDuct pipe)pipe.enablePreset(r.actionValue);}
            case POWER_LIMIT->{if(parent instanceof PowerDuct d)d.limit(r.actionValue);}
            case PULSE,SINGLE_PULSE->{
                var plug=parent.plug(r.to);
                if(plug!=null)plug.pulse(r.action==Action.SINGLE_PULSE);
            }
            case PATTERN->{
                if(external(w,r.to) instanceof Filler filler&&r.actionValue>=0&&r.actionValue<ShapePlan.Kind.values().length){
                    var plan=new ShapePlan(ShapePlan.Kind.values()[r.actionValue]);
                    for(int i=0;i<variant.actions;i++)if(r.signals[i]>=0)plan=plan.change(i,r.signals[i]);
                    if(filler.plan().inverted())plan=plan.invert();
                    filler.command(plan);
                }
            }
            case MACHINE_OFF,MACHINE_ON,MACHINE_LOOP->{
                var target=external(w,r.to);
                if(target!=null&&target.id.equals("filler"))target.control(r.action.ordinal()-Action.MACHINE_OFF.ordinal()+1);
            }
            default->{}
        }
        return 0;
    }
    int tick(ServerLevel w){
        int start=0,emit=0;boolean group=variant.and,old=lit;
        lit=false;actions=triggers=0;
        for(int i=0;i<rows.length;i++){
            boolean hit=test(w,rows[i]);if(hit)triggers|=1<<i;
            group=variant.and?group&&hit:group||hit;
            if((joins&(1<<i))!=0)continue;
            if(group)for(int j=start;j<=i;j++){
                actions|=1<<j;
                if(rows[j].action!=Action.NONE){
                    lit=true;emit|=execute(w,rows[j]);
                }
            }
            group=variant.and;start=i+1;
        }
        if(lit!=old)parent.sync();
        return emit;
    }
    private void saveConfig(ValueOutput v){
        v.putInt("Joins",joins);
        for(int i=0;i<rows.length;i++)rows[i].save(v.child("Row"+i));
    }
    private void readConfig(ValueInput v){
        joins=v.getIntOr("Joins",0)&((1<<(rows.length-1))-1);
        for(int i=0;i<rows.length;i++)rows[i].load(v.childOrEmpty("Row"+i));
    }
    void save(ValueOutput v,boolean display){
        v.putBoolean("Lit",lit);if(!display)saveConfig(v.child("Config"));
    }
    void load(ValueInput v){lit=v.getBooleanOr("Lit",false);v.child("Config").ifPresent(this::readConfig);}
    public boolean copy(ItemStack copier,Player user){
        if(!copier.is(item("gate_copier")))return false;
        var reg=parent.getLevel().registryAccess();var data=Stacks.data(copier);
        boolean paste=data.contains("Program");
        if(paste){
            readConfig(TagValueInput.create(ProblemReporter.DISCARDING,reg,data.getCompoundOrEmpty("Program")));
            parent.changed();
        }else{
            if(Arrays.stream(rows).noneMatch(r->r.test!=Test.NONE||r.action!=Action.NONE)){
                if(user!=null)user.sendOverlayMessage(Component.translatable("legacy.buildcraft.chat.gateCopier.noInformation"));
                return false;
            }
            var v=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,reg);
            saveConfig(v);Stacks.update(copier,t->t.put("Program",v.buildResult()));Stacks.active(copier,true);
        }
        if(user!=null)user.sendOverlayMessage(Component.translatable("legacy.buildcraft.chat.gateCopier."+(paste?"gatePasted":"gateCopied")));
        return true;
    }
    public void open(Player user){
        if(!copy(user.getMainHandItem(),user)&&!copy(user.getOffhandItem(),user))GateMenu.open(this,user);
    }
}
