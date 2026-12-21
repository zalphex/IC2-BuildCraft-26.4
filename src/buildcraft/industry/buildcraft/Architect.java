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


import static industry.ic2.Readings.*;

public final class Architect extends Station {
    private UUID volume;
    private Area box;
    private boolean checked;
    private Snapshot.Scan scan;
    private String title="",author="";
    private int start,end;
    private final ScanTrail trail=new ScanTrail();
    private ScanTrail.Pass pending;
    private long retry,scanTime;
    private HolderGetter.Provider access;
    Architect(BlockPos p,BlockState s){super(p,s,2);}
    public Area box(){return box;}
    public boolean byMarker(){return volume==null;}
    public String title(){return title;}
    public void title(String value){
        String name=Card.clean(value,64);if(!name.equals(title)){title=name;changed();sync();}
    }
    public int from(){return start;}
    public int to(){return end;}
    public long scanTime(){return scanTime;}
    public List<ScanTrail.Pass> scans(){return trail.visible(level.getGameTime());}
    @Override public boolean wrench(Player player,BlockHitResult hit){return false;}
    @Override public boolean canPlaceItem(int slot,ItemStack s){return slot==0&&Card.snapshot(s);}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack s,Direction face){return slot==1;}
    @Override public boolean open(Player p,BlockHitResult hit){return box!=null&&super.open(p,hit);}
    @Override public void placed(net.minecraft.world.entity.LivingEntity user,ItemStack item){
        super.placed(user,item);
        if(user!=null)author=user.getName().getString();
        if(!(level instanceof ServerLevel w)||box!=null)return;
        var pos=worldPosition.relative(facing().getOpposite());var v=Regions.get(w).at(pos);
        if(v!=null){
            if(!Construction.valid(v.area())||!v.acquire(this,false,false))return;
            volume=v.id;box=v.area();
        }else if(w.getBlockEntity(pos) instanceof Marker m&&!m.path){
            box=m.bounds();if(!Construction.valid(box)){box=null;return;}m.take();
        }
        checked=true;changed();sync();
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state){
        if(level instanceof ServerLevel w&&volume!=null){
            var v=Regions.get(w).get(volume);if(v!=null)v.release(worldPosition);
        }
        super.preRemoveSideEffects(pos,state);
    }
    @Override public Boolean hasWork(){return box!=null&&Card.snapshot(getItem(0))&&getItem(1).isEmpty();}
    @Override protected boolean work(ServerLevel w){
        if(!checked){
            checked=true;
            if(volume!=null){
                var v=Regions.get(w).get(volume);
                if(v==null||!v.area().equals(box)||!v.acquire(this,false,false)){volume=null;box=null;changed();sync();}
            }
        }
        if(!hasWork()){
            releaseWorkArea();
            if(scan!=null||duration!=0){scan=null;progress=duration=0;changed();}
            return box!=null;
        }
        boolean template=getItem(0).is(item("template"));
        if(scan==null||scan.template!=template){
            access=w.registryAccess();scan=new Snapshot.Scan(box,template,worldPosition.relative(facing().getOpposite()),facing());
            duration=(int)box.volume();progress=0;retry=0;
        }
        if(w.getGameTime()<retry)return true;
        start=scan.cursor();
        var accessible=(java.util.function.Predicate<BlockPos>)p->
            Settings.loading.get()==Settings.Load.NONE?w.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(p)):reach(w,p);
        boolean progressed=scan.next(w,accessible)>0;
        end=progress=scan.cursor();
        if(progressed){
            active(w);scanTime=w.getGameTime();pending=new ScanTrail.Pass(start,end,scanTime);
            trail.record(start,end,scanTime);sync();
        }
        if(scan.finished()){
            var plan=scan.collect(w,accessible);
            if(plan==null){renew(w);return true;}
            releaseWorkArea();
            var key=Plans.save(plan,w.registryAccess());
            if(!Plans.valid(key)){retry=w.getGameTime()+100;return true;}
            Milestones.grant(this,"architect");
            var output=new Card.Header(key,template,owner,author,System.currentTimeMillis(),title).stack();
            removeItem(0,1);setItem(1,output);
            scan=null;changed();
        }
        if(!progressed&&scan==null)sync();return true;
    }
    @Override public void readings(Readings d){
        super.readings(d);
        if(box!=null){d.put(E,box.width());d.put(F,box.height());d.put(G,box.depth());}
        d.put(A,scan!=null);d.put(B,retry>0);d.put(C,scan!=null&&scan.template);
    }
    private void state(ValueOutput v){
        v.putString("Title",title);
        if(volume!=null)v.store("Volume",UUIDUtil.CODEC,volume);
        if(box!=null)v.store("Box",Area.CODEC,box);
    }
    private void state(ValueInput v){
        box=v.read("Box",Area.CODEC).filter(Construction::valid).orElse(null);
        title=Card.clean(v.getStringOr("Title",""),64);volume=v.read("Volume",UUIDUtil.CODEC).orElse(null);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);state(out);out.putString("Author",author);
        if(scan!=null)out.store("Draft",CompoundTag.CODEC,scan.save(access));
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);state(in);author=in.getStringOr("Author","");checked=false;scan=null;access=in.lookup();
        if(box!=null)in.read("Draft",CompoundTag.CODEC).ifPresent(tag->{
            try{scan=Snapshot.Scan.restore(box,tag,access);duration=(int)box.volume();progress=scan.cursor();}
            catch(RuntimeException ignored){progress=0;}
        });
    }
    @Override protected void writeDisplay(CompoundTag tag,HolderGetter.Provider registries){
        var v=TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING,registries);
        state(v);tag.merge(v.buildResult());
        if(box!=null)tag.putLongArray("ScanTrail",trail.snapshot(level.getGameTime()));
    }
    @Override public void handleUpdateTag(ValueInput in){
        var was=box;state(in);
        long now=level==null?0:level.getGameTime();
        if(box==null||!box.equals(was))trail.clear();
        if(box==null)return;
        var full=in.read("ScanTrail",com.mojang.serialization.Codec.LONG_STREAM).orElse(null);
        if(full!=null){
            trail.clear();
            full.limit(ScanTrail.TICKS*2L).forEach(n->trail.read(n,now,box.volume()));
        }
        var batch=in.getLongOr("Scan",-1L);
        if(batch>=0)trail.read(batch,now,box.volume());
        var visible=trail.visible(now);
        if(!visible.isEmpty()){
            var latest=visible.getLast();start=latest.from();end=latest.to();scanTime=latest.tick();
        }
    }
    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket(){
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this,(entity,registry)->{
            var output=TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING,registry);
            state(output);
            if(pending!=null&&box!=null){
                output.putLong("Scan",pending.pack(level.getGameTime()));
                pending=null;
            }
            return output.buildResult();
        });
    }
}
