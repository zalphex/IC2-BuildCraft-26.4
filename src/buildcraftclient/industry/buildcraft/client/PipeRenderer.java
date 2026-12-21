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

final class PipeRenderer {
    private static final Identifier COAT=texture("transport/pipes/colour_item_box");
    private static final Identifier ON=texture("silicon/gates/gate_on");
    private static final Identifier PULSE=texture("silicon/plugs/pulsar_dynamic_on"),PAUSE=texture("silicon/plugs/pulsar_dynamic_off");
    private static final Identifier[] WIRES=new Identifier[16];
    static {
        for(int i=0;i<16;i++)WIRES[i]=texture("transport/wires/"+(i==8?"silver":DyeColor.byId(i).getName()));
    }
    private PipeRenderer(){}
    static boolean dynamic(Duct d){
        if(d.mounted()!=null)return true;
        if(d instanceof ItemDuct items)return !items.loads().isEmpty();
        if(d instanceof FluidDuct fluids)return !fluids.liquid().isEmpty();
        if(d instanceof PowerDuct power)for(var side:ALL)if(power.intensity(side)>0)return true;
        return false;
    }
    static void collect(Drawing s,Duct d,double time,Vec3 eye){
        if(d instanceof ItemDuct items)for(var j:items.loads())load(s,d,j,time);
        if(d instanceof FluidDuct f)liquids(s,f,time);
        if(d instanceof PowerDuct e)power(s,e,time);
        var mounted=d.mounted();
        if(mounted==null)return;
        for(var side:ALL){
            var plug=mounted.plug(side);
            if(plug!=null)plug(s,d,plug,time);
        }
        if(mounted.wired())wires(s,mounted);
    }
    private static void load(Drawing s,Duct d,ItemDuct.Journey j,double time){
        var stack=j.stack();
        if(stack.isEmpty()||time>j.end()+2)return;
        var model=item(d,stack);
        int n=stack.getCount(),copies=n>48?5:n>32?4:n>16?3:n>1?2:1;
        var id=BuiltInRegistries.ITEM.getKey(stack.getItem());
        long seed=(id.getNamespace().hashCode()^id.getPath().hashCode())&2147483647;
        var side=j.side();
        var motion=ClientOptions.rotation.get().apply(j.inward()?side.getOpposite():side);
        var position=Vec3.atCenterOf(BlockPos.ZERO).relative(side,j.offset(time));
        int dye=j.dye(),light=s.lightCoords;
        s.parts.add((pose,out)->{
            pose.pushPose();pose.translate(position);
            var rng=copies==1?null:new Random(seed);
            for(int i=0;i<copies;i++){
                pose.pushPose();
                if(i>0)pose.translate((rng.nextFloat()*2-1)*.08f,(rng.nextFloat()*2-1)*.08f,(rng.nextFloat()*2-1)*.08f);
                turn(pose,Direction.SOUTH,motion);pose.scale(.3f,.3f,.3f);
                model.submit(pose,out,light,OverlayTexture.NO_OVERLAY,0);
                pose.popPose();
            }
            if(dye>=0&&dye<16)out.submitCustomGeometry(pose,RenderTypes.entityTranslucent(COAT),(p,b)->
                surfaces(p,b,light,0xff000000|PipeModel.LIGHT[dye],63,-.2f,-.2f,-.2f,.2f,.2f,.2f,0,0,1,1));
            pose.popPose();
        });
    }
    private static void liquids(Drawing s,FluidDuct f,double time){
        var fluid=s.liquid(f,f.liquid());if(fluid==null)return;
        boolean vertical=f.connected(fluid.gas()?Direction.DOWN:Direction.UP),horizontal=false;
        for(var side:ALL){
            if(!f.connected(side))continue;
            int i=side.ordinal();
            float frac=Math.clamp(f.visible(i,time)/f.capacity,0,1);
            if(frac<=0)continue;
            float offset=(float)((time*.016*f.direction(i)%1+1)%1);
            boolean upright=side.getAxis().isVertical();
            horizontal|=!upright;
            float r=upright?.24f*(float)Math.sqrt(frac):.24f;
            float y=upright?.5f-r:fluid.gas()?.74f-.48f*frac:.26f;
            float Y=upright?.5f+r:fluid.gas()?.74f:.26f+.48f*frac;
            s.parts.add((pose,out)->{
                pose.pushPose();facing(pose,Direction.WEST,side);
                for(int v=0;v<=1;v++){
                    float a=v-offset,lo=Math.max(0,-a),hi=Math.min(1,.26f-a);
                    if(lo>=hi)continue;
                    pose.pushPose();pose.translate(a,0,0);
                    fluid.box(pose,out,lo,y,.5f-r,hi,Y,.5f+r,15|(lo>0?16:0)|(hi<1?32:0),0);
                    pose.popPose();
                }
                pose.popPose();
            });
        }
        float mid=Math.clamp(f.visible(FluidDuct.CENTER,time)/f.capacity,0,1);
        if(mid<=0)return;
        boolean pool=horizontal||!vertical;
        s.parts.add((pose,out)->{
            if(pool)fluid.paint(pose,out,.26f,.26f,.26f,.74f,.74f,.74f,mid);
            if(vertical){
                float r=.24f*mid,start=pool?.26f+.48f*mid:.26f;
                fluid.box(pose,out,.5f-r,fluid.gas()?.26f:start,.5f-r,.5f+r,fluid.gas()?1-start:.74f,.5f+r,63,0);
            }
        });
    }
    private static void power(Drawing s,PowerDuct d,double time){
        int max=0;
        for(var side:ALL)max=Math.max(max,d.intensity(side));
        if(max<=0)return;
        var tex=sprite("transport/pipes/"+(d.spec.flow()==Duct.Flow.RF?"rf_flow":"power_flow"));
        float mid=.248f*Math.min(max/1e6f,1);
        s.parts.add((pose,out)->out.submitCustomGeometry(pose,RenderTypes.entityCutout(tex.atlasLocation()),(p,b)->
            surfaces(p,b,FULL,-1,63,.5f-mid,.5f-mid,.5f-mid,.5f+mid,.5f+mid,.5f+mid,
                tex.getU(.25f-.5f*mid),tex.getV(.25f-.5f*mid),tex.getU(.25f+.5f*mid),tex.getV(.25f+.5f*mid))));
        for(var side:ALL){
            float radius=.248f*Math.clamp(d.intensity(side)/1e6f,0,1);
            if(!d.connected(side)||radius<=0)continue;
            float offset=(float)(((d.direction(side)*time*.15)%1+1)%1)*.5f;
            s.parts.add((pose,out)->{
                pose.pushPose();facing(pose,Direction.WEST,side);
                out.submitCustomGeometry(pose,RenderTypes.entityCutout(tex.atlasLocation()),(p,b)->{
                    float a=.5f-radius,A=.5f+radius,X=.502f-mid;
                    surfaces(p,b,FULL,-1,15,0,a,a,X,A,A,tex.getU(offset),tex.getV(a/2),tex.getU(offset+X/2),tex.getV(A/2));
                    surfaces(p,b,FULL,-1,16,0,a,a,X,A,A,tex.getU(a/2),tex.getV(a/2),tex.getU(A/2),tex.getV(A/2));
                });
                pose.popPose();
            });
        }
    }
    private static void wires(Drawing s,Mounts mounted){
        var segments=mounted.segments();
        for(int i=0;i<8;i++){
            int dye=mounted.wire(i);if(dye<0)continue;
            int corner=i;
            boolean bright=mounted.on(i);
            float v=bright?.9375f:0;
            int light=bright?FULL:s.lightCoords;
            s.parts.add((pose,out)->out.submitCustomGeometry(pose,RenderTypes.entitySolid(WIRES[dye]),(p,b)->{
                for(var segment:segments){
                    if(segment.a()!=corner)continue;
                    var box=segment.box();
                    float x=(float)box.minX,y=(float)box.minY,z=(float)box.minZ,X=(float)box.maxX,Y=(float)box.maxY,Z=(float)box.maxZ;
                    float a=X-x>Y-y?x:y,A=X-x>Y-y?X:Y;
                    if(Z-z>A-a){a=z;A=Z;}
                    surfaces(p,b,light,-1,63,x,y,z,X,Y,Z,a,v,A,v+.0625f);
                }
            }));
        }
    }
    private static void plug(Drawing s,Duct d,Mounts.Plug plug,double time){
        var model=item(d,plug.stack);
        var side=plug.side;
        boolean running=plug.running(),gate=plug.gate!=null,pulse=plug.id.equals("pulsar"),manual=plug.manual(),auto=plug.automatic();
        int light=s.lightCoords;
        float pos=(float)(Math.abs(plug.phase(time)-.5)*.25-.0000625);
        s.parts.add((pose,out)->{
            pose.pushPose();pose.translate(.5,.5,.5);turn(pose,Direction.WEST,side);
            model.submit(pose,out,light,OverlayTexture.NO_OVERLAY,0);
            pose.translate(-.5,-.5,-.5);
            if(gate&&running)out.submitCustomGeometry(pose,RenderTypes.entityCutout(ON),(p,b)->{
                surfaces(p,b,FULL,-1,15,.1186f,.3748f,.3748f,.2564f,.6252f,.6252f,.125f,.3125f,.25f,.6875f);
                surfaces(p,b,FULL,-1,48,.1186f,.3748f,.3748f,.2564f,.6252f,.6252f,.3125f,.3125f,.6875f,.6875f);
            });
            if(pulse){
                out.submitCustomGeometry(pose,RenderTypes.entityCutout(running?PULSE:PAUSE),(p,b)->{
                    int lit=running?FULL:light;
                    surfaces(p,b,lit,-1,15,pos,.375f,.375f,pos+.125f,.625f,.625f,running?.25f:.3625f,.375f,.375f,.625f);
                    surfaces(p,b,lit,-1,48,pos,.375f,.375f,pos+.125f,.625f,.625f,.375f,.375f,.625f,.625f);
                });
                for(int k=0;k<4;k++){
                    solid(pose,out,auto?FULL:light,auto?0xffff9999:0xff222222,.15625f,.40625f,.30625f,.21875f,.46875f,.3125f);
                    solid(pose,out,manual?FULL:light,manual?0xff99ff99:0xff222222,.15625f,.53125f,.30625f,.21875f,.59375f,.3125f);
                    pose.translate(.5,.5,.5);pose.rotateDegrees(Axis.XP,90);pose.translate(-.5,-.5,-.5);
                }
            }
            pose.popPose();
        });
    }
}
