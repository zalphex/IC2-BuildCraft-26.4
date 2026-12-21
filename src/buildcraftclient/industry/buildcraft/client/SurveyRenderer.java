package industry.buildcraft.client;

import java.util.*;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import industry.ic2.*;
import industry.ic2.client.BoxFaces;
import industry.buildcraft.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.*;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import org.joml.Quaternionf;
import static industry.buildcraft.BuildCraft.key;
import static industry.buildcraft.client.Drawing.*;

import net.minecraft.util.context.ContextKey;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import static industry.buildcraft.SurveyView.*;

final class SurveyRenderer {
    private static volatile List<Shape> view=List.of();
    private static final Map<Shape,ShapePlan.Mask> masks=new WeakHashMap<>();
    private static final String[] SPRITES={"marker_volume_connected","marker_path_connected","marker_volume_signal","marker_volume_possible",
        "marker_path_possible","marker_volume_connected","marker_volume_signal","stripes_read","stripes_write","marker_default_possible"};
    private static final ContextKey<Drawing> DRAW=new ContextKey<>(key("surveys"));
    static void register(IEventBus bus){
        bus.addListener((RegisterClientPayloadHandlersEvent e)->e.register(SurveyView.ID,(data,context)->view=data.shapes()));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e)->view=List.of());
        NeoForge.EVENT_BUS.addListener(SurveyRenderer::extract);
        NeoForge.EVENT_BUS.addListener((SubmitCustomGeometryEvent e)->{
            Drawing s=e.getLevelRenderState().getRenderData(DRAW);
            if(s!=null)for(var part:s.parts)part.draw(e.getPoseStack(),e.getSubmitNodeCollector());
        });
    }
    private static void extract(ExtractLevelRenderStateEvent e){
        var user=Minecraft.getInstance().player;var shapes=view;
        var pin=DebugView.pinnedStation();
        if(user==null||shapes.isEmpty()&&pin==null)return;
        var s=new Drawing();var cam=e.getCamera().position();
        if(pin!=null)Inspection.extract(s,pin,cam);
        var eye=user.getEyePosition();var look=user.getLookAngle();
        var visible=e.getFrustum();
        Shape selected=null;Survey.Line.Hit best=null;
        if(user.isHolding(BuildCraft.item("marker_connector"))){
            for(var shape:shapes)if(shape.type()==POSSIBLE||shape.type()==ROUTE){
                if(Area.of(shape.a(),shape.b()).bounds().distanceToSqr(eye)>10)continue;
                var hit=new Survey.Line(shape.a(),shape.b(),shape.type()==ROUTE).hit(eye,look);
                if(hit.near()&&(best==null||hit.compareTo(best)<0)){selected=shape;best=hit;}
            }
        }
        for(var shape:shapes){
            var bounds=Area.of(shape.a(),shape.b()).bounds().inflate(.13);
            if(!visible.isVisible(bounds))continue;
            int type=shape.type();String path="core/lasers/"+SPRITES[selected==shape?9:type];
            if(type==CONNECTED||type>=VOLUME){
                var a=new Area(shape.a(),shape.b());
                box(s,a,cam,path,type==CONNECTED);
                if(type>=VOLUME&&(shape.extra()&15)!=0){
                    addon(s,Regions.slotBox(a,(shape.extra()&15)-1).getCenter().subtract(cam));
                    if((shape.extra()>>4&31)!=0&&Construction.valid(a))preview(e,s,cam,shape,a);
                }
            }else{
                var a=Vec3.atCenterOf(shape.a()).subtract(cam);
                var b=Vec3.atCenterOf(shape.b()).subtract(cam);
                var step=b.subtract(a).normalize().scale(type==SIGNAL?0:.125);
                segment(s,path,a.add(step),b.subtract(step),type==PATH?.062305f:.03125f);
            }
        }
        if(!s.parts.isEmpty())e.getRenderState().setRenderData(DRAW,s);
    }
    /** Crop very long lines near the viewer before the per-block texture repeat. */
    private static void segment(Drawing s,String path,Vec3 start,Vec3 end,float r){
        var vector=end.subtract(start);double length=vector.length();
        if(length<.0001)return;
        if(length>160||start.lengthSqr()>25600){
            var unit=vector.scale(1/length);double projection=-start.dot(unit);
            double distance=start.add(unit.scale(projection)).lengthSqr();
            if(distance>25600)return;
            double extent=Math.sqrt(25600-distance);
            double a=Math.max(0,Math.floor(projection-extent)),b=Math.min(length,Math.ceil(projection+extent));
            if(b<=a)return;
            end=start.add(unit.scale(b));start=start.add(unit.scale(a));
        }
        s.beam(path,start,end,r,FULL,-1);
    }
    static void box(Drawing s,Area area,Vec3 origin,String path,boolean centers){
        Vec3 min=Vec3.atLowerCornerOf(area.min()).subtract(origin);
        if(centers)min=min.add(.5,.5,.5);
        var span=area.max().subtract(area.min());
        if(!centers)span=span.offset(1,1,1);
        int axes=(span.getX()>0?1:0)|(span.getY()>0?2:0)|(span.getZ()>0?4:0);
        for(int mask=0;mask<=axes;mask++){
            if((mask&~axes)!=0)continue;
            var point=min.add((mask&1)==0?0:span.getX(),(mask&2)==0?0:span.getY(),(mask&4)==0?0:span.getZ());
            int targets=axes&~mask;
            if((targets&1)!=0)segment(s,path,point,point.add(span.getX(),0,0),.062305f);
            if((targets&2)!=0)segment(s,path,point,point.add(0,span.getY(),0),.062305f);
            if((targets&4)!=0)segment(s,path,point,point.add(0,0,span.getZ()),.062305f);
        }
    }
    private static void preview(ExtractLevelRenderStateEvent e,Drawing s,Vec3 camera,Shape shape,Area area){
        if(area.bounds().distanceToSqr(camera)>128*128)return;
        var mask=masks.computeIfAbsent(shape,k->ShapePlan.decode(k.extra()>>4).compile(area));
        var w=e.getLevel();var frustum=e.getFrustum();
        var data=new ArrayList<BlockPos>();var eye=BlockPos.containing(camera);
        var lo=area.min();var hi=area.max();
        // Keep a dense live preview bounded close to the camera. The complete perimeter remains visible.
        int r=area.volume()<=65536?160:26;
        for(int x=Math.max(lo.getX(),eye.getX()-r);x<=Math.min(hi.getX(),eye.getX()+r);x++)
            for(int z=Math.max(lo.getZ(),eye.getZ()-r);z<=Math.min(hi.getZ(),eye.getZ()+r);z++){
                if(!frustum.isVisible(new AABB(x,lo.getY(),z,x+1,hi.getY()+1,z+1)))continue;
                for(int y=Math.max(lo.getY(),eye.getY()-r);y<=Math.min(hi.getY(),eye.getY()+r);y++){
                    if(!mask.at(x-lo.getX(),y-lo.getY(),z-lo.getZ()))continue;
                    var p=new BlockPos(x,y,z);
                    if(w.isLoaded(p)&&w.isEmptyBlock(p)&&frustum.isVisible(new AABB(p)))data.add(p);
                }
            }
        if(data.isEmpty())return;
        data.sort(Comparator.comparingDouble((BlockPos p)->p.distToCenterSqr(camera)).reversed());
        s.parts.add((pose,out)->out.submitCustomGeometry(pose,RenderTypes.entityTranslucentCull(WHITE),(matrix,b)->{
            for(var p:data){
                float x=(float)(p.getX()-camera.x)+.1f,y=(float)(p.getY()-camera.y)+.1f,z=(float)(p.getZ()-camera.z)+.1f;
                surfaces(matrix,b,FULL,0x7fcccccc,12,x,y,z,x+.8f,y+.8f,z+.8f,0,0,1,1);
                surfaces(matrix,b,FULL,0x7f999999,48,x,y,z,x+.8f,y+.8f,z+.8f,0,0,1,1);
                surfaces(matrix,b,FULL,0x7f7f7f7f,1,x,y,z,x+.8f,y+.8f,z+.8f,0,0,1,1);
                surfaces(matrix,b,FULL,0x7fffffff,2,x,y,z,x+.8f,y+.8f,z+.8f,0,0,1,1);
            }
        }));
    }
    private static void addon(Drawing s,Vec3 pos){
        var tex=sprite("builders/addons/filler_planner");
        s.parts.add((pose,out)->{
            pose.pushPose();pose.translate(pos);
            float r=.0625f;
            out.submitCustomGeometry(pose,RenderTypes.entityCutout(tex.atlasLocation()),(p,b)->{
                for(var face:ALL){
                    int color=switch(face.getAxis()){case X->0xff999999;case Y->face==Direction.UP?-1:0xff7f7f7f;case Z->0xffcccccc;};
                    BoxFaces.face(p,b,FULL,color,face,-r,-r,-r,r,r,r,tex.getU0(),tex.getV0(),tex.getU1(),tex.getV1());
                }
            });
            pose.popPose();
        });
    }
}
