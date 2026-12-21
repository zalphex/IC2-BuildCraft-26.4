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

import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.saveddata.*;

/** Volume boxes live independently of block entities. Editing, planner attachment and
 * the machines' locks use different identities so overlapping boxes stay independent. */
public final class Regions extends SavedData {
    public static final SavedDataType<Regions> TYPE=new SavedDataType<>(key("volumes"),Regions::new,CompoundTag.CODEC.xmap(Regions::new,Regions::save));
    private final Map<UUID,Volume> volumes=new LinkedHashMap<>();
    private final Map<UUID,Volume> editing=new HashMap<>();
    private final Set<Volume> occupied=new HashSet<>();
    private int revision=1;
    public static Regions get(ServerLevel w){return w.getDataStorage().computeIfAbsent(TYPE);}
    public Collection<Volume> all(){return Collections.unmodifiableCollection(volumes.values());}
    public void changed(){revision++;setDirty();}
    public int revision(){return revision;}
    public Regions(){}
    public Regions(CompoundTag root){
        for(var value:root.getListOrEmpty("Volumes"))if(value instanceof CompoundTag tag){
            var area=tag.read("Area",Area.CODEC).orElse(null);if(area==null)continue;
            var id=tag.read("Id",UUIDUtil.CODEC).orElseGet(UUID::randomUUID);
            if(volumes.containsKey(id))continue;
            var v=new Volume(id,area);volumes.put(id,v);
            v.slot=tag.getIntOr("Slot",-1);
            if(v.slot>=0&&v.slot<8)v.plan=tag.getCompoundOrEmpty("Plan").copy();else v.slot=-1;
            var anchor=tag.read("Held",BlockPos.CODEC).orElse(null);
            var editor=tag.read("Player",UUIDUtil.CODEC).orElse(null);
            if(editor!=null&&anchor!=null&&editing.putIfAbsent(editor,v)==null)
                v.edit=new Edit(editor,anchor,tag.getDoubleOr("Distance",1.5),tag.read("Previous",Area.CODEC).orElse(area));
            for(var lock:tag.getListOrEmpty("Locks"))if(lock instanceof CompoundTag row){
                occupied.add(v);
                var pos=BlockPos.of(row.getLongOr("At",0));
                v.locks.put(pos,new Lease(row.getStringOr("Type",""),row.getBooleanOr("Write",false),row.getBooleanOr("Planner",false)));
            }
        }
    }
    public CompoundTag save(){
        var root=new CompoundTag();var list=new ListTag();
        for(var v:volumes.values()){
            var tag=new CompoundTag();tag.store("Area",Area.CODEC,v.area);tag.store("Id",UUIDUtil.CODEC,v.id);
            if(v.slot!=-1){tag.putInt("Slot",v.slot);tag.put("Plan",v.plan.copy());}
            if(v.edit!=null){
                tag.store("Held",BlockPos.CODEC,v.edit.anchor);tag.store("Player",UUIDUtil.CODEC,v.edit.player);
                tag.putDouble("Distance",v.edit.distance);tag.store("Previous",Area.CODEC,v.edit.previous);
            }
            var locks=new ListTag();
            v.locks.forEach((p,l)->{
                var row=new CompoundTag();row.putLong("At",p.asLong());row.putString("Type",l.machine);
                row.putBoolean("Write",l.write);row.putBoolean("Planner",l.planner);locks.add(row);
            });
            tag.put("Locks",locks);list.add(tag);
        }
        root.put("Volumes",list);return root;
    }
    private record Edit(UUID player,BlockPos anchor,double distance,Area previous){}
    private record Lease(String machine,boolean write,boolean planner){}
    public static AABB slotBox(Area area,int i){
        var box=area.bounds();
        var v=new Vec3((i&1)==0?box.minX:box.maxX,(i&2)==0?box.minY:box.maxY,(i&4)==0?box.minZ:box.maxZ);
        return new AABB(v,v).inflate(.0625);
    }
    public final class Volume {
        public final UUID id;
        private Area area;
        private int slot=-1;
        private CompoundTag plan=new CompoundTag();
        private Edit edit;
        private final Map<BlockPos,Lease> locks=new LinkedHashMap<>();
        Volume(UUID id,Area area){this.id=id;this.area=area;}
        public Area area(){return area;}
        public int slot(){return slot;}
        public CompoundTag plan(){return plan.copy();}
        public boolean locked(){return !locks.isEmpty();}
        public boolean writing(){return locks.values().stream().anyMatch(Lease::write);}
        public boolean reserved(){return locks.values().stream().anyMatch(Lease::planner);}
        public boolean editing(UUID player){return edit!=null&&edit.player.equals(player);}
        public boolean setPlan(CompoundTag data){
            if(slot<0||reserved())return false;
            plan=data.copy();changed();return true;
        }
        public boolean program(BlockPos holder,CompoundTag data){
            var lease=locks.get(holder);
            if(lease==null||!lease.planner||slot<0)return false;
            plan=data.copy();changed();return true;
        }
        public boolean install(int target){
            if(slot!=-1||target<0||target>7)return false;
            slot=target;changed();return true;
        }
        public boolean detach(){
            if(slot<0||reserved())return false;
            slot=-1;plan=new CompoundTag();changed();return true;
        }
        public boolean acquire(Station s,boolean write,boolean planner){
            if(edit!=null||planner&&slot<0)return false;
            var lease=new Lease(s.id,write,planner);
            if(!lease.equals(locks.put(s.getBlockPos().immutable(),lease))){occupied.add(this);changed();}
            return true;
        }
        public boolean usedBy(BlockPos p){return locks.containsKey(p);}
        public void release(BlockPos p){
            if(locks.remove(p)!=null){
                if(locks.isEmpty())occupied.remove(this);
                changed();
            }
        }
        public boolean start(UUID player,BlockPos corner,double distance){
            if(edit!=null||locked()||!area.contains(corner)||!area.corner(corner)||editingBy(player)!=null)return false;
            edit=new Edit(player,area.opposite(corner),Math.max(1.5,distance+.5),area);
            editing.put(player,this);changed();return true;
        }
        public void move(UUID player,Vec3 eye,Vec3 look,LevelHeightAccessor world){
            if(!editing(player))return;
            var pos=BlockPos.containing(eye.add(look.scale(edit.distance)));
            if(world.isOutsideBuildHeight(pos)||!Level.isInSpawnableBounds(pos))return;
            var result=Area.of(pos,edit.anchor);
            if(!area.equals(result)){area=result;changed();}
        }
        public boolean finish(UUID player,boolean undo){
            if(!editing(player))return false;
            if(undo)area=edit.previous;
            editing.remove(player,this);edit=null;changed();return true;
        }
    }
    public Volume at(BlockPos point){
        for(var box:volumes.values())if(box.area.contains(point))return box;return null;
    }
    public Volume get(UUID key){return volumes.get(key);}
    public Volume add(BlockPos point){
        if(at(point)!=null)return null;
        var box=new Volume(UUID.randomUUID(),new Area(point,point));volumes.put(box.id,box);changed();return box;
    }
    public boolean remove(Volume box){
        if(box==null||box.locked()||box.edit!=null||!volumes.remove(box.id,box))return false;
        changed();return true;
    }
    public Volume editingBy(UUID player){return editing.get(player);}
    public void tick(ServerLevel w){
        if(!editing.isEmpty())for(var v:editing.values()){
            var user=w.getPlayerByUUID(v.edit.player);
            if(user!=null&&user.mayBuild()&&!user.isSpectator())
                v.move(v.edit.player,user.getEyePosition(),user.getLookAngle(),w);
        }
        if((w.getGameTime()&15)!=0||occupied.isEmpty())return;
        for(var it=occupied.iterator();it.hasNext();){
            var v=it.next();
            if(v.locks.entrySet().removeIf(entry->{
                var p=entry.getKey();
                var ready=w.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
                if(ready==null)return false;
                var type=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(ready.getBlockState(p).getBlock());
                return !type.getNamespace().equals(BuildCraft.MODID)||!type.getPath().equals(entry.getValue().machine);
            }))changed();
            if(v.locks.isEmpty())it.remove();
        }
    }
    public record Selection(Volume box,int slot){}
    public Selection select(Vec3 from,Vec3 to){
        double best=Double.POSITIVE_INFINITY;Selection result=null;
        for(var box:volumes.values()){
            if(box.area.bounds().distanceToSqr(from)>20)continue;
            for(int i=0;i<8;i++){
                var hit=slotBox(box.area,i).clip(from,to);
                if(hit.isPresent()){
                    double dist=hit.get().distanceToSqr(from);
                    if(dist<best){best=dist;result=new Selection(box,i);}
                }
            }
        }
        return result;
    }
    public boolean interact(Player player,boolean install){
        var id=player.getUUID();var eye=player.getEyePosition();var end=eye.add(player.getLookAngle().scale(4));
        var selection=select(eye,end);
        if(install)return selection!=null&&selection.box.install(selection.slot);
        var editing=editingBy(id);boolean undo=player.isShiftKeyDown();
        if(selection!=null&&selection.box.slot==selection.slot&&!selection.box.reserved()){
            if(undo)return selection.box.detach();
            return SurveyTool.openPlan(player,selection.box);
        }
        if(editing!=null)return editing.finish(id,undo);
        if(undo){
            for(var box:volumes.values())if(box.area.bounds().clip(eye,end).isPresent())return remove(box);
            return false;
        }
        Volume selected=null;BlockPos corner=null;double best=Double.POSITIVE_INFINITY;
        for(var box:volumes.values()){
            if(box.locked()||box.edit!=null||box.area.bounds().distanceToSqr(eye)>16)continue;
            for(var p:box.area.corners()){
                var hit=new AABB(p).clip(eye,end);if(hit.isEmpty())continue;
                double d=hit.get().distanceTo(eye);
                if(d<best){best=d;selected=box;corner=p;}
            }
        }
        return selected!=null&&selected.start(id,corner,best);
    }
}
