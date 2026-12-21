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

final class QuarryRenderer {
    static void collect(Drawing s,Quarry q,float partial){
        if(q.frame()==null)return;
        var origin=Vec3.atLowerCornerOf(q.getBlockPos());
        var center=new Vec3(.5,.5,.5);
        var drill=q.drill(partial);
        int light=LightCoordsUtil.getLightCoords(q.getLevel(),q.frame().max());
        Direction face=q.facing();
        for(var d:ALL)if(q.outlet(d)){
            String name=d==Direction.UP?"top":d==Direction.DOWN?"bottom":d==face?"front":d==face.getOpposite()?"back":"side";
            var tex=sprite("builders/quarry/connected/"+name);
            int sideLight=LightCoordsUtil.getLightCoords(q.getLevel(),q.getBlockPos().relative(d));
            s.parts.add((pose,out)->out.submitCustomGeometry(pose,RenderTypes.entityCutout(tex.atlasLocation()),
                (p,b)->BoxFaces.face(p,b,sideLight,-1,d,-.0006f,-.0006f,-.0006f,1.0006f,1.0006f,1.0006f,tex.getU0(),tex.getV0(),tex.getU1(),tex.getV1())));
        }
        if(drill==null){
            SurveyRenderer.box(s,q.frame(),origin,"core/lasers/stripes_write",true);
            if(q.target()!=null)s.beam("core/lasers/power_low",center,Vec3.atCenterOf(q.target()).subtract(origin),.0625f,FULL,-1);
            return;
        }
        float phase=q.phase(partial),offset=1.25f;
        if(q.target()!=null){
            var shape=q.getLevel().getBlockState(q.target()).getShape(q.getLevel(),q.target());
            double height=shape.isEmpty()?.5:shape.bounds().getCenter().y;
            double f=phase<.9?1-phase/.9:(phase-.9)/.1;
            offset=(float)(height+f*(1.25-height));
        }
        var a=Vec3.atLowerCornerOf(q.frame().min()).subtract(origin);
        var b=Vec3.atLowerCornerOf(q.frame().max()).subtract(origin);
        var head=drill.subtract(origin).add(.5,0,.5);
        var top=new Vec3(head.x,b.y+.5,head.z);
        girder(s,new Vec3(a.x+.25,top.y,top.z),new Vec3(b.x+.75,top.y,top.z),false,light);
        girder(s,new Vec3(top.x,top.y,a.z+.25),new Vec3(top.x,top.y,b.z+.75),false,light);
        int lowerLight=LightCoordsUtil.getLightCoords(q.getLevel(),BlockPos.containing(drill).above());
        girder(s,head.add(0,1.25,0),top,false,LightCoordsUtil.smoothBlend(light,light,lowerLight,lowerLight));
        girder(s,head.add(0,offset,0),head.add(0,1+offset,0),true,lowerLight);
    }
    private static void girder(Drawing s,Vec3 start,Vec3 end,boolean bit,int light){
        var vec=end.subtract(start);float length=(float)vec.length();
        if(length<.0001f||length>4096)return;
        var sprite=sprite(bit?"builders/quarry/drill":"builders/frame/default");
        var rot=new Quaternionf().rotationTo(0,0,1,(float)vec.x,(float)vec.y,(float)vec.z);
        float radius=bit?.125f:.25f,v=bit?0:.25f;
        s.parts.add((pose,out)->{
            pose.pushPose();pose.translate(start);pose.rotate(rot);
            for(int i=0;i<2;i++){
                if(i==1)pose.rotateDegrees(Axis.ZP,90);
                int caps=i==0?12:0;
                out.submitCustomGeometry(pose,RenderTypes.entityCutout(sprite.atlasLocation()),(p,b)->{
                for(float a=0;a<length;a++){
                    float n=Math.min(a+1,length);
                    surfaces(p,b,light,-1,48,-radius,-radius,a,radius,radius,n,
                        sprite.getU0(),sprite.getV(v),sprite.getU(n-a),sprite.getV(v+radius*2));
                }
                surfaces(p,b,light,-1,caps,-radius,-radius,0,radius,radius,length,
                    sprite.getU(.5f-radius),sprite.getV(v),sprite.getU(.5f+radius),sprite.getV(v+radius*2));
                });
            }
            pose.popPose();
        });
    }
}
