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

import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.saveddata.*;

/** Unloaded landmarks are part of the survey. Only removal, never normal chunk eviction, cuts a connection. */
public final class Survey extends SavedData {
    public static final SavedDataType<Survey> TYPE=new SavedDataType<>(key("markers"),Survey::new,CompoundTag.CODEC.xmap(Survey::new,Survey::save));
    private final MarkerIndex markers=new MarkerIndex();
    private final Map<BlockPos,Chain> membership=new HashMap<>();
    private final Set<Chain> chains=new LinkedHashSet<>();
    private final Set<BlockPos> signals=new LinkedHashSet<>();
    private int revision=1;
    public record Chain(boolean path,List<BlockPos> points,boolean loop,Area box){
        Chain(boolean path,List<BlockPos> positions,boolean loop){this(path,List.copyOf(positions),loop,Area.around(positions));}
        public List<BlockPos> route(){
            if(!loop)return points;
            var result=new ArrayList<>(points);result.add(points.getFirst());return List.copyOf(result);
        }
        public Set<Direction.Axis> axes(){
            var used=EnumSet.noneOf(Direction.Axis.class);
            if(!path)for(var a:points)for(var b:points){
                var axis=alignment(a,b);if(axis!=null)used.add(axis);
            }
            return used;
        }
        boolean endpoint(BlockPos p){return !loop&&(points.getFirst().equals(p)||points.getLast().equals(p));}
        boolean fits(BlockPos p){
            if(path||points.contains(p))return false;
            if(box.corner(p))return true;
            var used=axes();
            for(var a:points){var axis=alignment(a,p);if(axis!=null&&!used.contains(axis))return true;}
            return false;
        }
        boolean merges(Chain other){
            if(this==other||other.path||path)return false;
            var a=axes();var b=other.axes();if(a.size()!=1||b.size()!=1||a.equals(b))return false;
            a.addAll(b);
            for(var from:points)for(var to:other.points){
                var axis=alignment(from,to);if(axis!=null&&!a.contains(axis))return true;
            }
            return false;
        }
    }
    public record Line(BlockPos a,BlockPos b,boolean path){
        public record Hit(double distance,double separation) implements Comparable<Hit>{
            public int compareTo(Hit other){
                int c=Double.compare(separation,other.separation);return c!=0?c:Double.compare(distance,other.distance);
            }
            public boolean near(){return distance<=3&&separation<.3;}
        }
        private static double distanceToRay(double x,double y,double z,Vec3 ray){
            double s=x*ray.x+y*ray.y+z*ray.z;
            x-=ray.x*s;y-=ray.y*s;z-=ray.z*s;
            return x*x+y*y+z*z;
        }
        public Hit hit(Vec3 eye,Vec3 look){
            return hitNormalized(eye,look.normalize());
        }
        private Hit hitNormalized(Vec3 eye,Vec3 ray){
            double x=a.getX()+.5,y=a.getY()+.5,z=a.getZ()+.5;
            double dx=b.getX()-a.getX(),dy=b.getY()-a.getY(),dz=b.getZ()-a.getZ();
            double lo=0,hi=1,span=.5,distance=0,separation=0;
            // Keep the ten bisections and tie direction of PositionUtil.findLineSkewPoint.
            for(int i=0;i<10;i++){
                double lx=x+dx*lo-eye.x, ly=y+dy*lo-eye.y, lz=z+dz*lo-eye.z;
                double rx=x+dx*hi-eye.x, ry=y+dy*hi-eye.y, rz=z+dz*hi-eye.z;
                double left=distanceToRay(lx,ly,lz,ray),right=distanceToRay(rx,ry,rz,ray);
                if(left<right){distance=lx*lx+ly*ly+lz*lz;separation=left;hi-=span;}
                else{distance=rx*rx+ry*ry+rz*rz;separation=right;lo+=span;}
                span*=.5;
            }
            return new Hit(Math.sqrt(distance),Math.sqrt(Math.max(0,separation)));
        }
    }
    public static Survey get(ServerLevel w){return w.getDataStorage().computeIfAbsent(TYPE);}
    public Survey(){}
    public Survey(CompoundTag root){
        for(long k:root.getLongArray("Landmarks").orElseGet(()->new long[0]))markers.put(BlockPos.of(k),false);
        for(long k:root.getLongArray("Paths").orElseGet(()->new long[0]))markers.put(BlockPos.of(k),true);
        for(long k:root.getLongArray("Signals").orElseGet(()->new long[0]))signals.add(BlockPos.of(k));
        for(var value:root.getListOrEmpty("Chains"))if(value instanceof CompoundTag tag){
            boolean path=tag.getBooleanOr("Path",false);
            var positions=Arrays.stream(tag.getLongArray("Points").orElseGet(()->new long[0])).mapToObj(BlockPos::of)
                .filter(p->Objects.equals(markers.get(p),path)&&!membership.containsKey(p)).distinct().toList();
            install(path,positions,path&&tag.getBooleanOr("Loop",false));
        }
    }
    public CompoundTag save(){
        var tag=new CompoundTag();
        for(boolean path:new boolean[]{false,true})tag.putLongArray(path?"Paths":"Landmarks",
            markers.save(path));
        tag.putLongArray("Signals",signals.stream().mapToLong(BlockPos::asLong).toArray());
        var list=new ListTag();
        for(var chain:chains){
            var row=new CompoundTag();row.putBoolean("Path",chain.path);row.putBoolean("Loop",chain.loop);
            row.putLongArray("Points",chain.points.stream().mapToLong(BlockPos::asLong).toArray());list.add(row);
        }
        tag.put("Chains",list);return tag;
    }
    private void update(){revision++;setDirty();}
    public int revision(){return revision;}
    public Set<Chain> connections(){return Collections.unmodifiableSet(chains);}
    public Set<BlockPos> powered(){return Collections.unmodifiableSet(signals);}
    public Chain chain(BlockPos p){return membership.get(p);}
    public Set<BlockPos> markers(){return Collections.unmodifiableSet(markers.keySet());}
    private static Direction.Axis alignment(BlockPos a,BlockPos b){
        boolean x=a.getX()!=b.getX(),y=a.getY()!=b.getY(),z=a.getZ()!=b.getZ();
        if((x?1:0)+(y?1:0)+(z?1:0)!=1)return null;
        return x?Direction.Axis.X:y?Direction.Axis.Y:Direction.Axis.Z;
    }
    private void install(boolean path,List<BlockPos> points,boolean loop){
        if(points.size()<2)return;
        var chain=new Chain(path,points,loop);
        chains.add(chain);
        for(var p:points)membership.put(p,chain);
    }
    private void clear(Chain c){
        if(c==null)return;
        chains.remove(c);for(var p:c.points)membership.remove(p);
    }
    public void add(BlockPos p,boolean path){
        if(Objects.equals(markers.get(p),path))return;
        if(markers.containsKey(p))remove(p);
        markers.put(p.immutable(),path);update();
    }
    public void signal(BlockPos p,boolean powered){
        if(powered?signals.add(p.immutable()):signals.remove(p))update();
    }
    public void remove(BlockPos p){
        if(markers.remove(p)==null)return;
        signals.remove(p);var c=chain(p);clear(c);
        if(c!=null){
            if(c.path){
                int index=c.points.indexOf(p);
                install(true,c.points.subList(0,index),false);
                install(true,c.points.subList(index+1,c.points.size()),false);
            }else{
                var points=new ArrayList<>(c.points);points.remove(p);
                install(false,points,false);
            }
        }
        update();
    }
    public void reverse(BlockPos p){
        var c=chain(p);if(c==null||!c.path)return;
        clear(c);install(true,c.points.reversed(),c.loop);update();
    }
    public void placed(BlockPos p){
        add(p,false);
        for(var q:candidates(p)){
            var c=chain(q);if(c!=null&&c.box.corner(p)&&connect(p,q))break;
        }
    }
    public void manual(BlockPos p){
        if(!Boolean.FALSE.equals(markers.get(p)))return;
        for(var next:candidates(p))connect(p,next);
        var c=chain(p);
        if(c!=null)for(var corner:c.box.corners())if(Boolean.FALSE.equals(markers.get(corner))&&chain(corner)==null)join(p,corner);
    }
    public boolean valid(BlockPos from,BlockPos to){
        if(from.equals(to))return false;
        var path=markers.get(from);
        if(path==null||!path.equals(markers.get(to)))return false;
        var a=chain(from);var b=chain(to);
        int limit=Settings.markerDistance.get();
        if(from.distSqr(to)>(long)limit*limit)return false;
        if(path){
            if(a==null)return b==null||b.endpoint(to);
            if(b==null)return a.endpoint(from);
            return !a.loop&&!b.loop&&(a!=b||a.points.size()>2)&&a.points.getLast().equals(from)&&b.points.getFirst().equals(to);
        }
        if(a!=null)return b==null?a.fits(to):a.merges(b);
        if(b!=null)return b.fits(from);
        if(alignment(from,to)==null)return false;
        var delta=to.subtract(from);
        var step=new BlockPos(Integer.signum(delta.getX()),Integer.signum(delta.getY()),Integer.signum(delta.getZ()));
        for(var p=from.offset(step);!p.equals(to);p=p.offset(step))if(Boolean.FALSE.equals(markers.get(p)))return false;
        return true;
    }
    public List<BlockPos> candidates(BlockPos p){
        var path=markers.get(p);
        if(path==null)return List.of();
        var out=new ArrayList<BlockPos>();int range=Settings.markerDistance.get();
        if(path){
            var chain=chain(p);
            if(chain!=null&&!chain.endpoint(p))return out;
            for(var pin:markers.around(p,range,true)){
                var q=pin.point();
                if(!p.equals(q)&&canPair(chain,p,q))out.add(q);
            }
            return out;
        }
        Set<Direction.Axis> used=chain(p)==null?Set.of():chain(p).axes();
        for(var d:Direction.values())if(!used.contains(d.getAxis())){
            var point=p.mutable();
            for(int i=1;i<=range;i++){
                point.move(d);
                if(Boolean.FALSE.equals(markers.get(point))){
                    if(valid(p,point))out.add(point.immutable());
                    break;
                }
            }
        }
        return out;
    }
    /** canConnect(from,to) || canConnect(to,from) for two distinct path pins in range. */
    private boolean canPair(Chain a,BlockPos from,BlockPos to){
        var b=chain(to);
        if(b==null)return a==null||a.endpoint(from);
        if(a==null)return b.endpoint(to);
        return !a.loop&&!b.loop&&(a!=b||a.points.size()>2)&&
            (a.points.getLast().equals(from)&&b.points.getFirst().equals(to)
                ||b.points.getLast().equals(to)&&a.points.getFirst().equals(from));
    }
    private interface EdgeVisitor{boolean accept(BlockPos a,BlockPos b,boolean path);}
    private void visit(BlockPos origin,int range,EdgeVisitor visit){
        int limit=Settings.markerDistance.get();
        long r2=(long)range*range, max2=(long)limit*limit;
        List<MarkerIndex.Pin> pathPins=null;
        for(var pin:markers.around(origin,range,false)){
            var p=pin.point();
            if(!pin.path()){
                for(var q:candidates(p))
                    if((p.asLong()<q.asLong()||q.distSqr(origin)>r2)&&!visit.accept(p,q,false))return;
                continue;
            }
            var chain=chain(p);
            if(chain!=null&&!chain.endpoint(p))continue;
            // Keep the halo. A line with only its higher-ordered endpoint visible is still selectable.
            if(pathPins==null)pathPins=markers.around(origin,(int)Math.min((long)range+limit,Integer.MAX_VALUE),true);
            for(var other:pathPins){
                var q=other.point();
                if(p.asLong()>=q.asLong()&&q.distSqr(origin)<=r2)continue;
                if(p.distSqr(q)<=max2&&canPair(chain,p,q)&&!visit.accept(p,q,true))return;
            }
        }
    }
    public List<Line> lines(BlockPos origin,int range){return lines(origin,range,Integer.MAX_VALUE);}
    public List<Line> lines(BlockPos origin,int range,int limit){
        if(limit<=0)return List.of();
        var result=new ArrayList<Line>();
        visit(origin,range,(p,q,path)->{
            result.add(new Line(p,q,path));
            return result.size()<limit;
        });
        return result;
    }
    public boolean connect(BlockPos from,BlockPos to){
        if(!valid(from,to))return false;
        join(from.immutable(),to.immutable());return true;
    }
    private void join(BlockPos from,BlockPos to){
        var a=chain(from);var b=chain(to);boolean path=markers.get(from);
        var points=new ArrayList<BlockPos>();
        if(a==null&&b==null){points.add(from);points.add(to);}
        else if(a!=null&&b!=null){
            points.addAll(a.points);
            if(a!=b)points.addAll(b.points);
        }else{
            var old=a==null?b:a;
            var point=a==null?from:to;
            var end=a==null?to:from;
            points.addAll(old.points);
            if(path&&points.getFirst().equals(end))points.addFirst(point);else points.add(point);
        }
        clear(a);if(a!=b)clear(b);
        install(path,points,a!=null&&a==b);
        update();
    }
    private static final class Aim implements EdgeVisitor {
        private final Vec3 eye,look;
        private Line selected;
        private Line.Hit nearest;
        Aim(Vec3 eye,Vec3 look){this.eye=eye;this.look=look.normalize();}
        @Override public boolean accept(BlockPos a,BlockPos b,boolean path){
            // An admissible hit must be within three blocks of the eye. A lower bound on
            // distance to the finite segment eliminates most candidates before ray testing.
            double x=a.getX()+.5-eye.x, y=a.getY()+.5-eye.y, z=a.getZ()+.5-eye.z;
            double dx=b.getX()-a.getX(), dy=b.getY()-a.getY(), dz=b.getZ()-a.getZ();
            double t=Math.clamp(-(x*dx+y*dy+z*dz)/(dx*dx+dy*dy+dz*dz),0,1);
            x+=t*dx;y+=t*dy;z+=t*dz;
            if(x*x+y*y+z*z>9.0000001)return true;
            var line=new Line(a,b,path);
            var hit=line.hitNormalized(eye,look);
            if(hit.near()&&(nearest==null||hit.compareTo(nearest)<0)){
                selected=line;nearest=hit;
            }
            return true;
        }
    }
    public Line aim(Vec3 eye,Vec3 look){
        var visitor=new Aim(eye,look);
        visit(BlockPos.containing(eye),Settings.markerDistance.get()+5,visitor);
        return visitor.selected;
    }
    public void collect(ServerLevel w,BlockPos p){
        var c=chain(p);if(c==null)return;
        for(var point:c.points){
            if(w.getBlockEntity(point) instanceof Marker marker&&marker.path==c.path)w.destroyBlock(point,true);
            else remove(point);
        }
    }
}
