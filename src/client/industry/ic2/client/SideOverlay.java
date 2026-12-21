package industry.ic2.client;

import com.mojang.blaze3d.vertex.*;
import industry.ic2.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.*;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;

/** Nine target regions projected on the face touched by the crosshair. */
final class SideOverlay {
    private static final float[] CUT={0,.25f,.75f,1};
    private static final int VALID=0x7f0000ff,HOVER=0x7f00ff00,LINE=0x80000000;
    private static final ContextKey<Selection> KEY=new ContextKey<>(Identifier.parse("ic2:side_overlay"));
    private static final Identifier WHITE=Identifier.withDefaultNamespace("textures/block/white_concrete.png");
    private record Selection(Vec3 offset,Direction face,Direction hover,int mask,boolean pipe){}
    static void register(){
        NeoForge.EVENT_BUS.addListener(SideOverlay::extract);
        NeoForge.EVENT_BUS.addListener(SideOverlay::submit);
    }
    private static void extract(ExtractLevelRenderStateEvent e){
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null||mc.gui.hud.isHidden()||mc.player.isSpectator()||
            !(mc.hitResult instanceof BlockHitResult hit)||hit.getType()!=HitResult.Type.BLOCK)return;
        var held=mc.player.getMainHandItem();
        if(held.isEmpty()||!(mc.level.getBlockEntity(hit.getBlockPos()) instanceof Machine machine))return;
        int mask=Tools.selectionMask(machine,held);
        if(mask==0)return;
        var pos=Vec3.atLowerCornerOf(hit.getBlockPos()).subtract(e.getCamera().position());
        e.getRenderState().setRenderData(KEY,new Selection(pos,hit.getDirection(),Tools.hitSide(hit),mask,machine instanceof LiquidPipe));
    }
    private static void submit(SubmitCustomGeometryEvent e){
        var s=e.getLevelRenderState().getRenderData(KEY);
        if(s==null)return;
        var pose=e.getPoseStack();
        pose.pushPose();pose.translate(s.offset);
        e.getSubmitNodeCollector().submitCustomGeometry(pose,RenderTypes.entityTranslucentCull(WHITE),(matrix,b)->draw(s,matrix,b));
        pose.popPose();
    }
    private static Direction region(Direction face,int u,int v){
        if(u!=1&&v!=1)return face.getOpposite();
        if(u!=1)return face.getAxis()==Direction.Axis.X?(u==0?Direction.NORTH:Direction.SOUTH):(u==0?Direction.WEST:Direction.EAST);
        if(v!=1)return face.getAxis()==Direction.Axis.Y?(v==0?Direction.NORTH:Direction.SOUTH):(v==0?Direction.DOWN:Direction.UP);
        return face;
    }
    private static void draw(Selection s,PoseStack.Pose matrix,VertexConsumer b){
        boolean valid=(s.mask&(1<<s.hover.ordinal()))!=0;
        for(int u=0;u<3;u++)for(int v=0;v<3;v++){
            Direction spin=region(s.face,u,v);
            boolean allowed=(s.mask&(1<<spin.ordinal()))!=0;
            if(allowed||s.hover==s.face&&valid){
                int color=s.pipe?spin==s.hover?LINE:0:spin==s.hover||!allowed?HOVER:VALID;
                if(color!=0)rect(matrix,b,s.face,CUT[u],CUT[v],CUT[u+1],CUT[v+1],.001f,color);
            }
        }
        for(float t:CUT){
            float a=Math.max(0,t-.005f),z=Math.min(1,t+.005f);
            rect(matrix,b,s.face,0,a,1,z,.002f,LINE);
            rect(matrix,b,s.face,a,0,z,1,.002f,LINE);
        }
        if(!valid||s.pipe||s.hover==s.face)return;
        if(s.hover!=s.face.getOpposite())rect(matrix,b,s.hover,0,0,1,1,.001f,HOVER);
        else for(var d:Mining.SIDES)if(d.getAxis()!=s.face.getAxis()){
            if(s.face.getAxis()==Direction.Axis.Y||s.face.getAxis()==Direction.Axis.Z&&d.getAxis()==Direction.Axis.Y){
                rect(matrix,b,d,0,0,.25f,1,.001f,HOVER);
                rect(matrix,b,d,.75f,0,1,1,.001f,HOVER);
            }else{
                rect(matrix,b,d,0,0,1,.25f,.001f,HOVER);
                rect(matrix,b,d,0,.75f,1,1,.001f,HOVER);
            }
        }
    }
    private static void rect(PoseStack.Pose matrix,VertexConsumer b,Direction d,float u,float v,float U,float V,float z,int color){
        float at=d.getAxisDirection()==Direction.AxisDirection.POSITIVE?1+z:-z;
        int light=LightCoordsUtil.FULL_BRIGHT;
        switch(d.getAxis()){
            case X->BoxFaces.face(matrix,b,light,color,d,at,v,u,at,V,U,0,0,1,1);
            case Y->BoxFaces.face(matrix,b,light,color,d,u,at,v,U,at,V,0,0,1,1);
            case Z->BoxFaces.face(matrix,b,light,color,d,u,v,at,U,V,at,0,0,1,1);
        }
    }
}
