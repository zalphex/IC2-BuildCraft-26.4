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

/** The same immutable program drives the filler, its planner, the preview and gate actions. */
public record ShapePlan(Kind kind,int first,int second,int third,boolean inverted) {
    public interface Mask { boolean at(int x,int y,int z); }
    public enum Parameter {
        UP("stairs_ascend","stairs_descend"),
        CENTER("center_4","center_0","center_1","center_2","center_5","center_8","center_7","center_6","center_3"),
        SIDE("arrow_right","arrow_down","arrow_left","arrow_up"),
        AXIS("axis_y","axis_z","axis_x"),
        HOLLOW("filled_inner","filled_outer","hollow"),
        TURN("rotation_0","rotation_1","rotation_2","rotation_3"),
        FACE("face_down","face_up","face_north","face_south","face_west","face_east");
        public final List<String> icons;
        Parameter(String... names){icons=List.of(names);}
        public int count(){return icons.size();}
        public String icon(int index){return "builders/filler/parameters/"+icons.get(Math.floorMod(index,count()));}
    }
    public enum Kind {
        NONE,CLEAR,FILL,BOX,FRAME,PYRAMID,STAIRS,TRIANGLE,SQUARE,PENTAGON,HEXAGON,OCTAGON,ARC,SEMI_CIRCLE,CIRCLE,
        SPHERE,SPHERE_HALF,SPHERE_QUARTER,SPHERE_EIGHTH;
        public boolean plane(){return ordinal()>=7&&ordinal()<=14;}
        public String tag(){return (plane()?"2d_":"")+name().toLowerCase(Locale.ROOT);}
        public String icon(){return "builders/filler/patterns/"+tag();}
        public Component title(){return Component.translatable("legacy.buildcraft.fillerpattern."+tag());}
        public List<Parameter> options(){
            return switch(this){
                case NONE,CLEAR,FILL,BOX,FRAME -> List.of();
                case PYRAMID -> List.of(Parameter.UP,Parameter.CENTER);
                case STAIRS -> List.of(Parameter.UP,Parameter.SIDE);
                case SQUARE,OCTAGON -> List.of(Parameter.AXIS,Parameter.HOLLOW);
                case SPHERE -> List.of(Parameter.HOLLOW);
                case SPHERE_HALF -> List.of(Parameter.HOLLOW,Parameter.FACE);
                case SPHERE_QUARTER,SPHERE_EIGHTH -> List.of(Parameter.HOLLOW,Parameter.FACE,Parameter.TURN);
                default -> List.of(Parameter.AXIS,Parameter.HOLLOW,Parameter.TURN);
            };
        }
    }
    public static final ShapePlan NONE=new ShapePlan(Kind.NONE);
    private static final int[] DX={0,-1,0,1,1,1,0,-1,-1};
    private static final int[] DZ={0,-1,-1,-1,0,1,1,1,0};
    public ShapePlan(Kind kind){this(kind,0,kind.plane()?2:0,0,false);}
    public ShapePlan {
        var options=kind.options();
        first=options.size()>0?Math.floorMod(first,options.get(0).count()):0;
        second=options.size()>1?Math.floorMod(second,options.get(1).count()):0;
        third=options.size()>2?Math.floorMod(third,options.get(2).count()):0;
    }
    public int parameter(int i){return switch(i){case 0->first;case 1->second;case 2->third;default->0;};}
    public ShapePlan change(int i,int n){
        return new ShapePlan(kind,i==0?n:first,i==1?n:second,i==2?n:third,inverted);
    }
    public ShapePlan invert(){return new ShapePlan(kind,first,second,third,!inverted);}
    public ShapePlan select(int i){
        var next=new ShapePlan(Kind.values()[Math.floorMod(i,Kind.values().length)]);
        return inverted?next.invert():next;
    }
    public int encode(){return kind.ordinal()|first<<5|second<<9|third<<13|(inverted?1<<17:0);}
    public static ShapePlan decode(int code){
        int k=code&31;if(k>=Kind.values().length)return NONE;
        return new ShapePlan(Kind.values()[k],code>>5&15,code>>9&15,code>>13&15,(code&1<<17)!=0);
    }
    public CompoundTag tag(){var result=new CompoundTag();result.putInt("Shape",encode());return result;}
    public static ShapePlan read(CompoundTag tag){return decode(tag.getIntOr("Shape",0));}
    public Mask compile(Area box){
        if(kind==Kind.NONE)return (x,y,z)->false;
        int w=box.width(),h=box.height(),d=box.depth();
        Mask base=switch(kind){
            case CLEAR -> (x,y,z)->false;
            case FILL -> (x,y,z)->true;
            case BOX -> (x,y,z)->x==0||x==w-1||y==0||y==h-1||z==0||z==d-1;
            case FRAME -> (x,y,z)->(x==0||x==w-1?1:0)+(y==0||y==h-1?1:0)+(z==0||z==d-1?1:0)>=2;
            case PYRAMID -> (x,y,z)->{
                int layer=first==0?y:h-1-y;
                return (DX[second]<0||x>=layer)&&(DX[second]>0||x<w-layer)
                    &&(DZ[second]<0||z>=layer)&&(DZ[second]>0||z<d-layer);
            };
            case STAIRS -> (x,y,z)->{
                int layer=first==0?y:h-1-y;
                return switch(second){case 0->x>=layer;case 1->z>=layer;case 2->x<w-layer;default->z<d-layer;};
            };
            case SPHERE,SPHERE_HALF,SPHERE_QUARTER,SPHERE_EIGHTH -> ellipsoid(w,h,d);
            default -> new Section(this,w,h,d);
        };
        return inverted?(x,y,z)->!base.at(x,y,z):base;
    }
    private Mask ellipsoid(int w,int h,int d){
        int open=kind.ordinal()-Kind.SPHERE.ordinal();
        double[] c={(w-1)*.5,(h-1)*.5,(d-1)*.5},r={w*.5,h*.5,d*.5};
        var face=Direction.values()[second];int a=face.getAxis().ordinal(),skip=0;
        for(int i=0;i<open;i++){
            int turn=(third+i-1)&3;
            int k=i==0?a:(a+((turn&1)==1?1:2))%3;
            boolean positive=i==0?face.getAxisDirection()==Direction.AxisDirection.POSITIVE:turn>=2;
            skip|=1<<(k*2+(positive?1:0));c[k]+=positive?r[k]:-r[k];r[k]*=2;
        }
        // Every line through an ellipsoid is either empty or a single interval.
        // Its first/last voxels are exactly those with an open neighbour toward the corresponding side.
        int inner=skip;
        Mask inside=(x,y,z)->{
            double a0=(x-c[0])/r[0],a1=(y-c[1])/r[1],a2=(z-c[2])/r[2];
            return a0*a0+a1*a1+a2*a2<1;
        };
        if(first==0)return inside;
        return (x,y,z)->{
            if(!inside.at(x,y,z))return first==1;
            return (inner&1)==0&&!inside.at(x-1,y,z)||(inner&2)==0&&!inside.at(x+1,y,z)
                ||(inner&4)==0&&!inside.at(x,y-1,z)||(inner&8)==0&&!inside.at(x,y+1,z)
                ||(inner&16)==0&&!inside.at(x,y,z-1)||(inner&32)==0&&!inside.at(x,y,z+1);
        };
    }

    /** Rasterise only the cross-section, never the entire extruded volume. */
    private static final class Section implements Mask {
        final int axis,rotation,width,height;
        final BitSet pixels;
        Section(ShapePlan p,int w,int h,int d){
            axis=p.first;rotation=p.third;
            width=axis==2?h:w;height=axis==1?h:d;
            pixels=new BitSet(Math.multiplyExact(width,height));
            int a=((rotation&1)==0?width:height)-1,b=((rotation&1)==0?height:width)-1;
            int x=a/2,y=b/2;boolean seed=true;
            switch(p.kind){
                case TRIANGLE -> {
                    line(a,b,0,b);line(0,b,x,0);line(a,b,a-x,0);
                }
                case SQUARE -> poly(0,0,a,0,a,b,0,b,0,0);
                case PENTAGON -> {
                    int u=(int)Math.round(a*StrictMath.sin(Math.toRadians(18)));
                    int v=(int)Math.round(b*StrictMath.cos(Math.toRadians(54))/StrictMath.cos(Math.toRadians(18)));
                    line(u,0,a-u,0);line(a,v,a-u,0);line(a,v,a-x,b);line(0,v,x,b);line(0,v,u,0);
                }
                case HEXAGON -> {
                    int u=a/4;
                    line(u,0,a-u,0);line(a,y,a-u,0);line(a,b-y,a-u,b);
                    line(u,b,a-u,b);line(0,b-y,u,b);line(0,y,u,0);
                    seed=Settings.fixPolygons.get();
                }
                case OCTAGON -> {
                    // 8.0.0 has an empty genShape. Keep an opt-in reproduction of that mask.
                    if(!Settings.fixPolygons.get())return;
                    int u=(int)Math.round(a/(2+Math.sqrt(2))),v=(int)Math.round(b/(2+Math.sqrt(2)));
                    poly(u,0,a-u,0,a,v,a,b-v,a-u,b,u,b,0,b-v,0,v,u,0);
                }
                default -> {
                    if(a==0||b==0){line(0,0,a,b);return;}
                    int parts=p.kind==Kind.ARC?1:p.kind==Kind.SEMI_CIRCLE?2:4;
                    if(parts==1)x=a;if(parts<4)y=b;
                    arc(x,y,parts==1?a:a*.5,parts<4?b:b*.5,parts,a&1,b&1);
                }
            }
            if(seed&&p.second!=2)flood(index(x,y),p.second==1);
        }
        public boolean at(int x,int y,int z){return pixels.get((axis==2?y:x)+(axis==1?y:z)*width);}
        int index(int a,int b){
            return switch(rotation){
                case 1->width-1-b+a*width;
                case 2->width-1-a+(height-1-b)*width;
                case 3->b+(height-1-a)*width;
                default->a+b*width;
            };
        }
        void pixel(int a,int b){
            if(a<0||b<0||a>=((rotation&1)==0?width:height)||b>=((rotation&1)==0?height:width))return;
            pixels.set(index(a,b));
        }
        void poly(int... pairs){for(int i=2;i<pairs.length;i+=2)line(pairs[i-2],pairs[i-1],pairs[i],pairs[i+1]);}
        void line(int x,int y,int u,int v){
            int a=Math.abs(u-x)+1,b=Math.abs(v-y)+1;
            int n=Math.min(a,b),m=Math.max(a,b),sx=Integer.compare(u,x),sy=Integer.compare(v,y);
            for(int i=0,k=0;i<n;i++){
                int length=m/n+(i<m%n?1:0);
                for(int j=0;j<length;j++,k++)pixel(x+sx*(a>b?k:i),y+sy*(a>b?i:k));
            }
        }
        void arc(int x,int y,double rx,double ry,int count,int dx,int dy){
            // Two halves of a quadrant use different leading axes. Parity offsets handle even diameters.
            for(int pass=0;pass<2;pass++){
                double a=pass==0?rx:ry,b=pass==0?ry:rx;
                double aa=a*a,bb=b*b,error=2*bb+aa*(1-2*b);
                for(int i=0,j=(int)b;bb*i<=aa*j;i++){
                    int u=pass==0?i:j,v=pass==0?j:i;
                    pixel(x-u,y-v);
                    if(count>=2)pixel(x+u+dx,y-v);
                    if(count==4){pixel(x-u,y+v+dy);pixel(x+u+dx,y+v+dy);}
                    if(error>=0){error+=4*aa*(1-j);j--;}
                    error+=bb*(4*i+6);
                }
            }
        }
        void flood(int start,boolean outer){
            int size=width*height;
            var found=new BitSet(size);
            var queue=new it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue();
            queue.enqueue(start);
            while(!queue.isEmpty()){
                int i=queue.dequeueInt();
                if(found.get(i)||pixels.get(i))continue;
                found.set(i);
                if(i%width>0)queue.enqueue(i-1);if(i%width<width-1)queue.enqueue(i+1);
                if(i>=width)queue.enqueue(i-width);if(i<size-width)queue.enqueue(i+width);
            }
            if(outer)found.flip(0,size);
            pixels.or(found);
        }
    }
}
