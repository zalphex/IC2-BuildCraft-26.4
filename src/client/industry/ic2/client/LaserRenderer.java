package industry.ic2.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import industry.ic2.Laser;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/** Two crossed, double-sided planes and the end cap from IC2's 32 px atlas. */
final class LaserRenderer extends EntityRenderer<Laser,LaserRenderer.State> {
    private static final Identifier TEXTURE=Identifier.parse("ic2:textures/models/laser.png");
    static final class State extends EntityRenderState {float yaw,pitch;}
    LaserRenderer(EntityRendererProvider.Context context){super(context);}
    @Override public State createRenderState(){return new State();}
    @Override public void extractRenderState(Laser beam,State state,float partial){
        super.extractRenderState(beam,state,partial);
        var d=beam.getDeltaMovement();
        state.yaw=(float)-Math.atan2(d.z,d.x);
        state.pitch=(float)Math.atan2(d.y,Math.sqrt(d.x*d.x+d.z*d.z));
    }
    private static void v(PoseStack.Pose pose,VertexConsumer out,float x,float y,float z,float u,float v,float nx,float ny,float nz){
        out.addVertex(pose,x,y,z).setColor(-1).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0).setNormal(pose,nx,ny,nz);
    }
    @Override public void submit(State s,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
        super.submit(s,pose,out,camera);
        pose.pushPose();pose.rotate(Axis.YP.rotation(s.yaw));pose.rotate(Axis.ZP.rotation(s.pitch));
        pose.rotate(Axis.XP.rotationDegrees(45));pose.scale(.05625f,.05625f,.05625f);pose.translate(-4,0,0);
        out.submitCustomGeometry(pose,RenderTypes.entityCutout(TEXTURE),(p,b)->{
            v(p,b,-7,-2,-2,0,.15625f,-1,0,0);v(p,b,-7,-2,2,.15625f,.15625f,-1,0,0);
            v(p,b,-7,2,2,.15625f,.3125f,-1,0,0);v(p,b,-7,2,-2,0,.3125f,-1,0,0);
            v(p,b,-8,-2,0,0,0,0,0,1);v(p,b,8,-2,0,.5f,0,0,0,1);
            v(p,b,8,2,0,.5f,.15625f,0,0,1);v(p,b,-8,2,0,0,.15625f,0,0,1);
            v(p,b,-8,0,-2,0,0,0,-1,0);v(p,b,8,0,-2,.5f,0,0,-1,0);
            v(p,b,8,0,2,.5f,.15625f,0,-1,0);v(p,b,-8,0,2,0,.15625f,0,-1,0);
        });
        pose.popPose();
    }
}
