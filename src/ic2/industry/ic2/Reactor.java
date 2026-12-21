package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import static industry.ic2.ComponentItem.*;
import static industry.ic2.Stacks.*;

/**
 * Six rows use a fixed stride of nine even when one or more chambers are missing.
 * Process heat before energy, in row-major order. A component broken in pass one
 * must disappear immediately, including from the second pass of the same cycle.
 */
public final class Reactor extends MotorSound {
    @Override int band(boolean active){return output<=0?0:output<40?1:output<80?2:3;}
    static final int MAX_HEAT_BAND=10+54*2; // Base hull plus 54 heat-capacity plates.
    @Override int heatBand(){return heat<2000?0:Math.min(MAX_HEAT_BAND,heat/1000);}
    public static final int COLD=54,COLD_EMPTY=55,HOT=56,HOT_FILLED=57;
    private static final Direction[] SIDES=Direction.values();
    private static final int[][] ADJ=new int[54][];
    private static final int[][] SLOTS=new int[10][];
    static {
        for(int i=0;i<54;i++) {
            int[] tmp=new int[4];int k=0;
            if(i%9>0)tmp[k++]=i-1;
            if(i%9<8)tmp[k++]=i+1;
            if(i>=9)tmp[k++]=i-9;
            if(i<45)tmp[k++]=i+9;
            ADJ[i]=Arrays.copyOf(tmp,k);
        }
        for(int i=3;i<=9;i++) {
            int size=i;
            SLOTS[i]=java.util.stream.IntStream.range(0,58).filter(s->s>=54||s%9<size).toArray();
        }
    }
    private int width=3,vented,emitted,phase;
    private float output,modifier=1.0F;
    private boolean liquid,enabled;
    private final int[] recipients=new int[4];
    public Reactor(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);
        targetHeat=10000;
        phase=Math.floorMod(pos.hashCode(),20);
    }
    public int columns(){return width;}
    public int hu(){return emitted;}
    public boolean fluidCooled(){return liquid;}
    public float euPerTick(){return liquid?0:(float)(output*5*Balance.NUCLEAR.get());}
    public boolean enabled(){return enabled;}
    @Override public Machine fluidEndpoint(){return liquid?this:null;}
    // Invalidation makes a future lookup return null. A transfer already
    // holding the old handler must also respect closure of both tanks.
    @Override public boolean mayFill(int index,Direction side){return liquid&&super.mayFill(index,side);}
    @Override public boolean mayDrain(int index,Direction side){return liquid&&super.mayDrain(index,side);}
    @Override public int[] getSlotsForFace(Direction side){return SLOTS[width];}
    @Override public int slotLimit(int slot){return slot<54?1:64;}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack stack,Direction side){
        // InvSlotReactor is bidirectional. The bottom face gives the two
        // InvSlotOutput slots priority for as long as either holds a vessel.
        if(slot==COLD_EMPTY||slot==HOT_FILLED)return true;
        if(slot<0||slot>=54||slot%9>=width)return false;
        return side!=Direction.DOWN||getItem(COLD_EMPTY).isEmpty()&&getItem(HOT_FILLED).isEmpty();
    }
    @Override public boolean canPlaceItem(int slot,ItemStack s){
        if(slot==COLD)return liquid&&Vessels.contains(s,tank(0)::accepts);
        if(slot==HOT)return liquid&&(Vessels.refillable(s,tank(1).fluid()));
        if(slot<0||slot>=54||slot%9>=width||!(s.getItem() instanceof ComponentItem c))return false;
        return switch(c.part.kind()){
            case "Depleted","Tritium" -> false;
            case "HeatStorage" -> !liquid||wear(s)==0;
            default -> true;
        };
    }
    static boolean chamber(Level level,BlockPos pos){
        return level.getBlockState(pos).getBlock() instanceof MachineBlock b&&b.id.equals("reactor_chamber");
    }
    // Tick only the active core. Its chambers share the same heat but each
    // gets an independent chance, without any per-particle network traffic.
    static void clientTick(Level level,BlockPos pos,BlockState state,Machine machine){
        if(!(machine instanceof Reactor core)||core.visibleHeat()<2)return;
        showHeat(level,pos,core.visibleHeat());
        for(var direction:SIDES){
            var adjacent=pos.relative(direction);
            if(level.isLoaded(adjacent)&&chamber(level,adjacent))showHeat(level,adjacent,core.visibleHeat());
        }
    }
    private static void showHeat(Level world,BlockPos pos,int band){
        var rng=world.getRandom();
        if(rng.nextInt(8)!=0)return;
        int count=rng.nextInt(band);
        for(int i=0;i<count;i++)world.addParticle(ParticleTypes.SMOKE,
            pos.getX()+rng.nextFloat(),pos.getY()+.95,pos.getZ()+rng.nextFloat(),0,0,0);
        count-=rng.nextInt(4)+3;
        for(int i=0;i<count;i++)world.addParticle(ParticleTypes.FLAME,
            pos.getX()+rng.nextFloat(),pos.getY()+1,pos.getZ()+rng.nextFloat(),0,0,0);
    }
    static int adjacentCores(Level level,BlockPos pos){
        int n=0;
        for(var direction:SIDES){
            var other=pos.relative(direction);
            if(!level.hasChunkAt(other))return -1;
            if(level.getBlockState(other).getBlock() instanceof MachineBlock b&&b.id.equals("nuclear_reactor"))n++;
        }
        return n;
    }
    private void refreshPorts(ServerLevel world){
        world.invalidateCapabilities(worldPosition);
        EnergyGrid.invalidate(world,worldPosition);
        for(var pos:BlockPos.betweenClosed(worldPosition.offset(-2,-2,-2),worldPosition.offset(2,2,2))){
            if(world.isLoaded(pos)&&world.getBlockEntity(pos) instanceof Port port){
                port.forget();
                world.invalidateCapabilities(pos.immutable());
                EnergyGrid.invalidate(world,pos);
            }
        }
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state){
        if(level instanceof ServerLevel server)refreshPorts(server);
        super.preRemoveSideEffects(pos,state);
    }
    private int countChambers() {
        int n=3;
        for(var dir:SIDES) {
            var p=worldPosition.relative(dir);
            if(level.isLoaded(p)&&chamber(level,p))n++;
        }
        return n;
    }
    private static boolean wall(Level level,BlockPos pos) {
        var block=level.getBlockState(pos).getBlock();
        if(block instanceof MachineBlock machine)return switch(machine.id){
            case "reactor_access_hatch","reactor_redstone_port","reactor_fluid_port" -> true;
            default->false;
        };
        return BuiltInRegistries.BLOCK.getKey(block).toString().equals("ic2:reactor_vessel");
    }
    private boolean sealed(boolean checkSignal) {
        boolean port=false;
        for(var pos:BlockPos.betweenClosed(worldPosition.offset(-2,-2,-2),worldPosition.offset(2,2,2))){
            if(pos.distChessboard(worldPosition)!=2)continue;
            if(!wall(level,pos))return false;
            if(checkSignal&&level.getBlockState(pos).getBlock() instanceof MachineBlock b
                &&b.id.equals("reactor_redstone_port")&&level.hasNeighborSignal(pos))port=true;
        }
        if(port)enabled=true;
        return true;
    }
    private boolean enclosure() {
        if(width!=9||!sealed(false))return false;
        for(var pos:BlockPos.betweenClosed(worldPosition.offset(-4,-4,-4),worldPosition.offset(4,4,4))){
            if(pos.equals(worldPosition)||!level.isLoaded(pos))continue;
            if(level.getBlockState(pos).getBlock() instanceof MachineBlock b&&b.id.equals("nuclear_reactor")
                &&level.getBlockEntity(pos) instanceof Reactor core && core.countChambers()==9&&core.sealed(false))return false;
        }
        return sealed(true);
    }
    private Part part(int i){
        var s=getItem(i);
        return s.getItem() instanceof ComponentItem c?c.part:null;
    }
    private boolean acceptsHeat(int slot) {
        Part part=part(slot);
        if(part==null)return false;
        return switch(part.kind()) {
            case "Vent","HeatStorage","HeatSwitch"->true;
            case "Condensator"->wear(getItem(slot))<part.limit();
            default->false;
        };
    }
    private int alter(int slot,int amount) {
        var s=getItem(slot);var p=part(slot);
        if(p==null)return amount;
        if(p.kind().equals("Condensator")){
            if(amount<0)return amount;
            int n=Math.min(p.limit()-wear(s),amount);wear(s,wear(s)+n);return amount-n;
        }
        int next=wear(s)+amount;
        if(next>p.limit()){
            setItem(slot,ItemStack.EMPTY);
            return p.limit()-next+1;
        }
        wear(s,Math.max(0,next));
        return Math.min(0,next);
    }
    private void cool(int slot,int n){
        int left=alter(slot,-n);
        if(left<=0)vented+=left+n;
    }
    private float power(Part p){return p.kind().equals("MOX")?1.0F+4.0F*heat/targetHeat:1.0F;}
    private boolean pulse(Part rod,int other,boolean heating) {
        Part p=part(other);
        if(p==null)return false;
        var s=getItem(other);
        switch(p.kind()){
            case "Uranium","MOX" -> {if(!heating)output+=power(p);}
            case "Reflector" -> {
                if(!heating)output+=power(rod);
                else if(p.limit()>0) {
                    if(wear(s)+1>=p.limit())setItem(other,ItemStack.EMPTY);
                    else wear(s,wear(s)+1);
                }
            }
            case "Isotope" -> {
                if(heating){
                    int n=wear(s)+1+heat/3000;
                    if(n>=p.limit())setItem(other,of("ic2:re_enriched_uranium"));else wear(s,n);
                }
            }
            case "Lithium" -> {
                if(heating){
                    int n=wear(s)+heat/3000;
                    if(n>=p.limit())setItem(other,of("ic2:tritium_fuel_rod"));else wear(s,n);
                }
            }
            default -> {return false;}
        }
        return true;
    }
    private void fuel(int slot,Part p,boolean heating) {
        if(!enabled)return;
        for(int cell=0;cell<p.first();cell++){
            int pulses=1+p.first()/2;
            if(!heating)for(int pulse=0;pulse<pulses;pulse++)output+=power(p);
            for(int other:ADJ[slot])if(pulse(p,other,heating))pulses++;
            if(!heating)continue;
            int remaining=2*pulses*(pulses+1);
            if(p.kind().equals("MOX")&&liquid&&heat>targetHeat/2)remaining*=2;
            int count=0;
            for(int other:ADJ[slot])if(acceptsHeat(other))recipients[count++]=other;
            for(int i=0;i<count&&remaining>0;i++){
                int delta=remaining/(count-i);
                remaining+=alter(recipients[i],delta)-delta;
            }
            heat+=Math.max(remaining,0);
        }
        if(!heating) {
            var rod=getItem(slot);
            if(wear(rod)+1>=p.limit())setItem(slot,of("ic2:depleted_"+Stacks.path(rod)));
            else wear(rod,wear(rod)+1);
        }
    }
    private static int equalize(Part part,double mine,double other,int capacity,boolean hull) {
        double f=other+mine/2;
        double raw=capacity/100.0*f;
        int n=Math.min(hull?part.second():part.first(),hull?(int)Math.round(raw):(int)raw);
        if(f<1.0)n=part.first()/2;
        if(f<0.75)n=part.first()/4;
        if(f<0.5)n=part.first()/8;
        if(f<0.25)n=1;
        return Long.compare(Math.round(mine*10),Math.round(other*10))*n;
    }
    private void exchange(int slot,Part p){
        double mine=wear(getItem(slot))*100.0/p.limit();
        int change=0;
        if(p.first()>0)for(int other:ADJ[slot])if(acceptsHeat(other)){
            Part component=part(other);
            int cap=component.limit();
            double fraction=component.kind().equals("Condensator")?0:wear(getItem(other))*100.0/cap;
            int n=equalize(p,mine,fraction,cap,false);
            change+=alter(other,n)-n;
        }
        if(p.second()>0){
            int n=equalize(p,mine,heat*100.0/targetHeat,targetHeat,true);
            heat+=n;change-=n;
        }
        alter(slot,change);
    }
    private void process(int i,boolean heating){
        Part p=part(i);
        if(p==null)return;
        if(p.kind().equals("Uranium")||p.kind().equals("MOX")){fuel(i,p,heating);return;}
        if(!heating)return;
        switch(p.kind()){
            case "Plating"->{targetHeat+=p.first();modifier*=p.modifier();}
            case "HeatPack"->{
                int count=getItem(i).getCount(),target=count*p.first();
                if(heat<target)for(int other:ADJ[i])if(acceptsHeat(other)){
                    int current=part(other).kind().equals("Condensator")?0:wear(getItem(other));
                    int n=Math.min(count*p.second(),target-current);
                    if(n>0)alter(other,n);
                }
            }
            case "Vent"->{
                int drain=Math.min(heat,p.second());
                if(drain>0){
                    if(alter(i,drain)>0)return;
                    heat-=drain;
                }
                if(part(i)!=null)cool(i,p.first());
            }
            case "VentSpread"->{for(int other:ADJ[i])if(acceptsHeat(other))cool(other,p.first());}
            case "HeatSwitch"->exchange(i,p);
        }
    }
    private void coolLiquid(){
        loadTank(COLD,COLD_EMPTY,0);unloadTank(HOT,HOT_FILLED,1);
        var input=tank(0);var out=tank(1);
        double scale=40*Balance.FLUID_REACTOR.get();
        if(scale<=0){heat+=vented;return;}
        int available=(int)(scale*vented);
        boolean water=input.is("minecraft:water");
        int hu=(int)Math.round(water?Balance.HX_WATER.get():20*Balance.HX_COOLANT.get());
        if(hu<=0){heat+=vented;return;}
        String fluid=water?"ic2:hot_water":"ic2:hot_coolant";
        int n=out.fill(fluid,Math.min(input.amount(),available/hu),true);
        emitted=input.drain(n,true)*hu;
        heat+=(int)((available-emitted)/scale);
    }
    private BlockPos random(ServerLevel world) {
        var rng=world.getRandom();
        BlockPos pos;
        do{pos=worldPosition.offset(rng.nextInt(5)-2,rng.nextInt(5)-2,rng.nextInt(5)-2);}while(pos.equals(worldPosition));
        return pos;
    }
    private void meltdown(ServerLevel world){
        float power=10,scale=modifier;
        for(int i=0;i<54;i++){
            Part p=part(i);
            if(p==null)continue;
            switch(p.kind()){
                case "Uranium","MOX"->power+=2*p.first();
                case "Reflector"->power--;
                case "HeatPack"->{
                    float influence=getItem(i).getCount()/10f;
                    if(influence>0&&influence<1)scale*=influence;
                    else power+=influence;
                }
                case "Plating"->scale*=p.modifier();
            }
            setItem(i,ItemStack.EMPTY);
        }
        for(var dir:SIDES) {
            var pos=worldPosition.relative(dir);
            if(chamber(world,pos))world.removeBlock(pos,false);
        }
        world.removeBlock(worldPosition,false);
        IndustrialBlast.explode(world,worldPosition,Math.min(Balance.REACTOR_LIMIT.get().floatValue(),power*scale),0.01F,IndustrialBlast.Type.NUCLEAR);
    }
    private void effects(ServerLevel world) {
        if(heat<4000||Balance.REACTOR_LIMIT.get()<=0)return;
        float rate=(float)heat/targetHeat;
        if(rate>=1){meltdown(world);return;}
        var rng=world.getRandom();
        if(rate>=0.85F&&rng.nextFloat()<=0.2F*modifier) {
            var pos=random(world);var s=world.getBlockState(pos);
            if(s.isAir()||s.getDestroySpeed(world,pos)>=0&&!s.hasBlockEntity()){
                boolean melt=s.is(BlockTags.MINEABLE_WITH_PICKAXE)||s.is(BlockTags.DIRT)||s.is(Blocks.CLAY)||s.is(Blocks.LAVA);
                world.setBlockAndUpdate(pos,(melt?Blocks.LAVA:Blocks.FIRE).defaultBlockState());
            }
        }
        if(rate>=0.7F)for(var e:world.getEntitiesOfClass(LivingEntity.class,new AABB(worldPosition).inflate(3)))
            e.hurtServer(world,Protection.damage(world,"radiation"),(int)(rng.nextInt(4)*modifier));
        if(rate>=0.5F&&rng.nextFloat()<=modifier) {
            var pos=random(world);
            if(world.getBlockState(pos).is(Blocks.WATER))world.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
        }
        if(rate>=0.4F&&rng.nextFloat()<=modifier) {
            var pos=random(world);var s=world.getBlockState(pos);
            if(!s.hasBlockEntity()&&(s.is(BlockTags.LOGS)||s.is(BlockTags.PLANKS)||s.is(BlockTags.LEAVES)||s.is(BlockTags.WOOL)))
                world.setBlockAndUpdate(pos,Blocks.FIRE.defaultBlockState());
        }
    }
    private void cycle(ServerLevel world) {
        output=0;emitted=0;vented=0;
        if(!world.hasChunksAt(worldPosition.offset(-8,-8,-8),worldPosition.offset(8,8,8)))return;
        int priorWidth=width;boolean priorLiquid=liquid;
        width=countChambers();
        enabled=powered();
        for(var dir:SIDES){
            var p=worldPosition.relative(dir);
            if(chamber(world,p)&&world.hasNeighborSignal(p))enabled=true;
        }
        liquid=enclosure();
        if(width!=priorWidth||liquid!=priorLiquid)refreshPorts(world);
        if(Balance.NUCLEAR.get()<=0)enabled=false;
        for(int i=0;i<54;i++)if(!getItem(i).isEmpty()&&(i%9>=width||part(i)==null)){
            Block.popResource(world,worldPosition,getItem(i));setItem(i,ItemStack.EMPTY);
        }
        targetHeat=10000;modifier=1;
        for(int pass=0;pass<2;pass++)for(int row=0;row<54;row+=9)for(int col=0;col<width;col++)process(row+col,pass==0);
        if(liquid)coolLiquid();
        effects(world);
        changed();
    }
    @Override boolean perform(ServerLevel world){
        if(++phase>=20){phase=0;cycle(world);}
        fraction+=euPerTick();produced=(int)fraction;fraction-=produced;
        if(vented>0||emitted>0)active(world);
        return !isRemoved()&&(output>0||heat>=1000);
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        phase=Math.clamp(in.getIntOr("Phase",phase),0,19);
        width=Math.clamp(in.getIntOr("Columns",3),3,9);
        liquid=in.getBooleanOr("Liquid",false);
        output=in.getFloatOr("Pulse",0);
        targetHeat=in.getIntOr("MaxHeat",10000);
        emitted=in.getIntOr("Emitted",0);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        out.putInt("Phase",phase);out.putInt("Columns",width);out.putInt("MaxHeat",targetHeat);
        out.putBoolean("Liquid",liquid);out.putFloat("Pulse",output);out.putInt("Emitted",emitted);
    }
    public static final class Injector extends IndustrialMachine {
        private final boolean redstone;
        private static final int[] SLOTS={0,1,2,3,4,5,6,7,8};
        Injector(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
            super(type,pos,state);redstone=id.equals("rci_rsh");
        }
        @Override public int[] getSlotsForFace(Direction side){return SLOTS;}
        @Override public boolean canTakeItemThroughFace(int n,ItemStack s,Direction face){return false;}
        @Override public boolean canPlaceItem(int slot,ItemStack s){
            if(slot<9)return s.is(redstone?Items.REDSTONE_BLOCK:Items.LAPIS_BLOCK);
            return super.canPlaceItem(slot,s);
        }
        @Override boolean validUpgrade(ItemStack s){return s.is(ic("pulling_upgrade"))||s.is(ic("advanced_pulling_upgrade"));}
        @Override boolean accepts(Direction from){
            if(!super.accepts(from))return false;
            var adjacent=level.getBlockEntity(worldPosition.relative(from));
            return !(adjacent instanceof Reactor)&&!(adjacent instanceof Port port&&port.id.equals("reactor_chamber"));
        }
        @Override boolean perform(ServerLevel server){
            if(energy<1000)return false;
            int slot=0;
            while(slot<9&&!canPlaceItem(slot,getItem(slot)))slot++;
            if(slot==9)return false;
            var pos=worldPosition.relative(facing().getOpposite());
            if(!server.isLoaded(pos))return false;
            var adjacent=server.getBlockEntity(pos);
            var core=adjacent instanceof Reactor r?r:
                adjacent instanceof Port port&&port.id.equals("reactor_chamber")?port.core():null;
            if(core==null)return false;
            var type=ic(redstone?"rsh_condensator":"lzh_condensator");
            for(int i=0;i<54&&energy>=1000;i++){
                if(i%9>=core.columns())continue;
                var part=core.getItem(i);
                if(!part.is(type)||wear(part)<=limit(part)*0.85)continue;
                while(slot<9&&!canPlaceItem(slot,getItem(slot)))slot++;
                if(slot==9)break;
                getItem(slot).shrink(1);useEnergy(1000);
                wear(part,0);core.setChanged();
            }
            // The original RCI stays armed with a connected reactor, coolant
            // and enough EU even if no component crosses the threshold.
            return true;
        }
    }
    public static final class Port extends IndustrialMachine {
        private BlockPos lastCore;
        private long lastSearch=Long.MIN_VALUE;
        Port(BlockEntityType<Machine> type,BlockPos pos,BlockState state){super(type,pos,state);}
        private void forget(){lastCore=null;lastSearch=Long.MIN_VALUE;}
        private Reactor core() {
            if(level==null)return null;
            boolean chamber=id.equals("reactor_chamber");
            if(lastCore!=null){
                if(level.isLoaded(lastCore)&&level.getBlockEntity(lastCore) instanceof Reactor reactor
                    &&!reactor.isRemoved()&&(chamber||reactor.liquid))return reactor;
                forget();
            }
            if(chamber){
                for(var d:SIDES){
                    var pos=worldPosition.relative(d);
                    if(level.isLoaded(pos)&&level.getBlockEntity(pos) instanceof Reactor reactor){
                        lastCore=pos;return reactor;
                    }
                }
            }else{
                // Multiple sides can query the same fluid port every tick.
                // Cache a miss only for this tick and forget on shell changes.
                if(lastSearch==level.getGameTime())return null;
                lastSearch=level.getGameTime();
                for(var pos:BlockPos.betweenClosed(worldPosition.offset(-2,-2,-2),worldPosition.offset(2,2,2))){
                    if(pos.distChessboard(worldPosition)==2&&level.isLoaded(pos)
                        &&level.getBlockEntity(pos) instanceof Reactor reactor&&reactor.liquid){
                        lastCore=pos.immutable();return reactor;
                    }
                }
            }
            return null;
        }
        @Override public Machine endpoint(){return id.equals("reactor_fluid_port")?this:id.equals("reactor_redstone_port")?null:core();}
        @Override public Machine inventoryEndpoint(){return id.equals("reactor_chamber")||id.equals("reactor_access_hatch")?core():null;}
        @Override public Machine fluidEndpoint(){
            if(!id.equals("reactor_fluid_port")&&!id.equals("reactor_chamber"))return null;
            Reactor target=core();return target!=null&&target.liquid?target:null;
        }
        @Override protected boolean clock(ServerLevel world){return upgrades>0&&!getItem(UPGRADE).isEmpty();}
    }
}
