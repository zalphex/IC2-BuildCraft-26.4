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

import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;

/** Counter-current exchange in a horizontal 3-, 4- or 5-section assembly. Ends own the tanks. */
public final class Exchanger extends Station {
    public enum Process { OFF,PREPARING,RUNNING,STOPPING }
    private final Refinery.Access recipes=new Refinery.Access();
    private int role=1,length;
    private Process state=Process.OFF;
    private Exchanger end;
    private boolean check=true;
    public Exchanger(BlockPos pos,BlockState s){
        super(pos,s,0);
        duration=120;
        addTank("in",2000,true,true,f->role==0?recipes.get(level).heating.containsKey(f):role==2&&recipes.get(level).cooling.containsKey(f));
        addTank("out",2000,false,true,f->true);
    }
    public int role(){return role;}
    public int length(){return length;}
    public void clientTick(){if(start())advance();}
    public float phase(float t){
        return Math.clamp((progress+(state==Process.PREPARING?t:state==Process.STOPPING?-t:0))/120f,0,1);
    }
    public Process process(){return state;}
    public boolean start(){return role==0;}
    public boolean endpointSection(){return role==0||role==2;}
    private Direction left(){return facing().getAxis().isVertical()?Direction.EAST:facing().getClockWise();}
    public Direction input(){return start()?Direction.DOWN:left().getOpposite();}
    public Direction output(){return start()?left():Direction.UP;}
    @Override public Machine fluidEndpoint(){return endpointSection()?this:null;}
    @Override public ResourceHandler<FluidResource> fluidHandler(Direction d){
        return endpointSection()&&(d==null||d==input()||d==output())?super.fluidHandler(d):null;
    }
    @Override public boolean mayFill(int i,Direction d){return endpointSection()&&i==0&&(d==null||d==input());}
    @Override public boolean mayDrain(int i,Direction d){return endpointSection()&&(d==null||d==(i==0?input():output()));}
    @Override public void neighbor(Block b){check=true;}
    private List<Exchanger> line(){
        var values=new LinkedList<Exchanger>();values.add(this);
        for(var d:List.of(left(),left().getOpposite()))for(int i=1;i<6;i++){
            var p=worldPosition.relative(d,i);
            if(!level.isLoaded(p)){
                // A saved end might be on the other side of a chunk boundary.
                // A partial view must not disassemble the line and spill its fluids.
                var edge=d==left()?values.getFirst():values.getLast();
                if(edge.length>0&&edge.role!=(d==left()?0:2))return List.of();
                break;
            }
            if(!(level.getBlockEntity(p) instanceof Exchanger x)||x.facing()!=facing())break;
            if(x.isRemoved())return List.of();
            if(d==left())values.addFirst(x);else values.addLast(x);
        }
        return values;
    }
    /** Detach all ends before moving them, including on an in-place reversal. */
    private record Section(CompoundTag contents,int progress,Process state){
        Section(Exchanger x){this(detach(x),x.progress,x.state);}
        private static CompoundTag detach(Exchanger x){
            var out=TagValueOutput.createWithoutContext(net.minecraft.util.ProblemReporter.DISCARDING);
            for(var t:x.tanks()){t.save(out);t.drain(t.amount(),true);}
            return out.buildResult();
        }
        void give(Exchanger x){
            // Moving a section is not an external insertion. After a datapack
            // change an old input can still be drained even if its recipe is gone.
            var in=TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,x.getLevel().registryAccess(),contents);
            for(var t:x.tanks())t.load(in);
            x.progress=progress;x.state=state;
        }
    }
    private void configure(List<Exchanger> list){
        int n=list.size();boolean valid=n>=3&&n<=5;
        Section begin=null,finish=null;
        if(valid&&list.getFirst().start()&&list.getLast().role==2&&list.getFirst().length==n&&
            list.getFirst().end==list.getLast()&&list.stream().allMatch(t->t.length==n)){
            for(var x:list)x.check=false;
            return;
        }
        for(var x:list){
            if(x.endpointSection()){
                if(valid&&x.start()&&begin==null)begin=new Section(x);
                else if(valid&&!x.start()&&finish==null)finish=new Section(x);
                else x.spill();
            }
            x.end=null;x.progress=0;x.state=Process.OFF;
        }
        for(int i=0;i<n;i++){
            var x=list.get(i);
            x.length=valid?n:0;
            x.role=valid&&i==0?0:valid&&i==n-1?2:1;
            if(x.start()){x.end=list.getLast();if(begin!=null)begin.give(x);}
            if(x.role==2&&finish!=null)finish.give(x);
            int model=x.endpointSection()?x.role:n==1?1:i==0?5:i==n-1?3:4;
            if(x.getBlockState().getValue(StationBlock.EXCHANGER)!=model)
                level.setBlock(x.worldPosition,x.getBlockState().setValue(StationBlock.EXCHANGER,model),Block.UPDATE_CLIENTS);
            x.changed();x.sync();x.invalidateCapabilities();
            level.updateNeighborsAt(x.worldPosition,x.getBlockState().getBlock());
        }
        for(var x:list)x.check=false;
    }
    @Override public boolean wrench(Player player,BlockHitResult hit){
        var line=line();
        if(line.isEmpty())return false;
        if(line.size()==1)turn(left());
        else{
            var flipped=facing().getOpposite();
            for(var x:line)x.turn(flipped);
            configure(line.reversed());
        }
        return true;
    }
    private void advance(){
        if(state==Process.STOPPING){
            progress=Math.max(0,progress-1);if(progress==0)state=Process.OFF;
        }else if(state==Process.PREPARING||state==Process.RUNNING){
            if(++progress>=duration){progress=duration;state=Process.RUNNING;}
        }
    }
    private boolean process(ServerLevel w){
        if(end==null||end.isRemoved())return false;
        var hot=end.tank(0);var cold=tank(0);var cooled=tank(1);var warmed=end.tank(1);
        var catalog=recipes.get(w);
        var c=catalog.cooling.get(hot.fluid());var h=catalog.heating.get(cold.fluid());
        if(c==null||h==null||c.before()<=h.before())return false;
        int n=Math.min(Math.min(hot.amount(),cold.amount()),5<<(length-3));
        if(!h.out().isEmpty())n=warmed.fill(h.out(),n,false);
        if(!c.out().isEmpty())n=cooled.fill(c.out(),n,false);
        if(n==0)return false;
        if(state==Process.OFF)state=Process.PREPARING;
        else if(state==Process.RUNNING){
            if(!c.out().isEmpty())cooled.fill(c.out(),n,true);
            if(!h.out().isEmpty())warmed.fill(h.out(),n,true);
            cold.drain(n,true);hot.drain(n,true);
            if(w.getGameTime()%4==0){
                if(c.out().isEmpty())puff(w,worldPosition.relative(output()),net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE);
                if(h.out().isEmpty())puff(w,end.worldPosition.above(),net.minecraft.core.particles.ParticleTypes.CLOUD);
            }
        }
        return state!=Process.STOPPING;
    }
    private static void puff(ServerLevel w,BlockPos p,net.minecraft.core.particles.SimpleParticleType type){
        w.sendParticles(type,p.getX()+.5,p.getY()+.5,p.getZ()+.5,4,.09,.09,.09,.05);
    }
    @Override protected boolean work(ServerLevel w){
        if(check||start()&&(end==null||end.isRemoved())){
            var peers=line();
            if(peers.isEmpty()){check=true;return false;}
            configure(peers);
        }
        if(!endpointSection())return false;
        var before=state;
        boolean run=false;
        if(start()){
            advance();
            run=process(w);
            if(!run&&state!=Process.OFF)state=Process.STOPPING;
            if(run){active(w);end.active(w);}
        }
        int sent=autoOutput(1,output(),1000);
        if(sent>0)active(w);
        if(before!=state||fluidChanged(w,Settings.updateFactor()))sync();
        return run||sent>0;
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);read(in);check=true;
    }
    private void read(ValueInput in){
        role=Math.clamp(in.getIntOr("Role",1),0,2);length=Math.clamp(in.getIntOr("Length",0),0,5);
        state=Process.values()[Math.clamp(in.getIntOr("Process",0),0,3)];progress=Math.clamp(in.getIntOr("Ticks",0),0,120);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);out.putInt("Role",role);out.putInt("Length",length);out.putInt("Process",state.ordinal());
    }
    @Override protected void writeDisplay(CompoundTag tag,HolderGetter.Provider reg){
        super.writeDisplay(tag,reg);tag.putInt("Role",role);tag.putInt("Length",length);tag.putInt("Process",state.ordinal());tag.putInt("Ticks",progress);
    }
    @Override public void handleUpdateTag(ValueInput in){read(in);super.handleUpdateTag(in);}
}
