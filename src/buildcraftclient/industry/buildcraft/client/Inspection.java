package industry.buildcraft.client;

import industry.buildcraft.*;
import java.util.*;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.*;
import static industry.buildcraft.client.Drawing.*;

/** The handheld debugger's detached renderer. The camera may back away from a selected machine. */
final class Inspection {
    private record Point(BlockPos pos,int color){}
    private record Cone(BlockPos origin,long time,List<Point> points){}
    private static Cone cached;
    static void extract(Drawing s,Station machine,Vec3 camera){
        if(machine instanceof FactoryLaser laser){
            var origin=laser.getBlockPos();
            long now=laser.getLevel().getGameTime();
            if(cached==null||cached.time!=now||!cached.origin.equals(origin)){
                var points=new ArrayList<Point>(286);
                laser.trace((p,visible)->points.add(new Point(p,visible?0xff99ff99:0xff111199)));
                cached=new Cone(origin,now,List.copyOf(points));
            }
            var dots=cached.points();
            s.parts.add((pose,out)->out.submitCustomGeometry(pose,RenderTypes.entityCutout(WHITE),(matrix,b)->{
                for(var dot:dots){
                    var p=dot.pos;
                    float x=(float)(p.getX()-camera.x)+.25f,y=(float)(p.getY()-camera.y)+.25f,z=(float)(p.getZ()-camera.z)+.25f;
                    surfaces(matrix,b,FULL,dot.color,63,x,y,z,x+.5f,y+.5f,z+.5f,0,0,1,1);
                }
            }));
        }else if(machine instanceof Quarry q&&q.frame()!=null){
            var boxes=new ArrayList<AABB>();
            var area=q.frame();
            for(var c:q.areaChunks())boxes.add(new AABB(c.getMinBlockX()+.5,area.min().getY()+.5,c.getMinBlockZ()+.5,
                c.getMaxBlockX()+.5,area.max().getY()+.5,c.getMaxBlockZ()+.5));
            boxes.sort(Comparator.comparingDouble((AABB a)->a.getCenter().distanceToSqr(camera)).reversed());
            s.parts.add((pose,out)->out.submitCustomGeometry(pose,RenderTypes.entityTranslucentCull(WHITE),(matrix,b)->{
                for(var a:boxes)surfaces(matrix,b,FULL,0x5599ff99,63,
                    (float)(a.minX-camera.x),(float)(a.minY-camera.y),(float)(a.minZ-camera.z),
                    (float)(a.maxX-camera.x),(float)(a.maxY-camera.y),(float)(a.maxZ-camera.z),0,0,1,1);
            }));
        }
    }
}
