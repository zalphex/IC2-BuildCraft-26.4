package industry.ic2.client;

import java.util.*;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import industry.ic2.*;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.*;
import net.minecraft.resources.Identifier;
import net.minecraft.util.*;
import net.minecraft.world.phys.*;

/** Model geometry and rotations are from KineticGeneratorRotor. Render states never hold a live block entity. */
final class MechanismRenderer implements BlockEntityRenderer<Machine,MechanismRenderer.State> {
    private static final Identifier COVER=Identifier.parse("ic2:textures/block/transport/pipe_side.png");
    private static final Direction[] DIRECTIONS=Direction.values();
    private final Map<Integer,Model.Simple> models=new HashMap<>();
    private final Map<String,Identifier> textures=new HashMap<>();
    private final Map<Machine,Rotation> animations=new WeakHashMap<>();
    private static final class Rotation {
        double last;float angle;
        float advance(Machine r,float partial,float speed){
            double t=r.getLevel().getGameTime()+partial;
            if(last!=0&&t>=last)angle=(float)((angle+(t-last)*speed)%360);
            last=t;return angle;
        }
    }
    static final class State extends BlockEntityRenderState {
        int diameter,mask,tint;
        float angle;
        Direction facing;
        Identifier texture;
    }
    MechanismRenderer(BlockEntityRendererProvider.Context ctx){
        models.put(2,model(2));
        for(var spec:Rotor.TYPES.values()){
            textures.put(spec.id(),Identifier.parse("ic2:textures/item/rotor/"+spec.id().substring(6)+"_rotor_model.png"));
            models.computeIfAbsent(spec.diameter(),MechanismRenderer::model);
            models.computeIfAbsent((spec.diameter()+1)*2/3,MechanismRenderer::model);
        }
    }
    private static Model.Simple model(int diameter){
        MeshDefinition mesh=new MeshDefinition();
        float[][] angles={{0,-.5f,0},{3.1f,.5f,0},{4.7f,0,.5f},{1.5f,0,-.5f}};
        for(int i=0;i<4;i++){
            var a=angles[i];
            mesh.getRoot().addOrReplaceChild("blade"+i,CubeListBuilder.create().texOffs(0,0).addBox(0,0,-4,1,diameter*8,8),
                PartPose.offsetAndRotation(-8,0,0,a[0],a[1],a[2]));
        }
        return new Model.Simple(LayerDefinition.create(mesh,32,256).bakeRoot(),RenderTypes::entityCutout);
    }
    @Override public State createRenderState(){return new State();}
    @Override public boolean shouldRender(Machine m,Vec3 eye){
        return (m instanceof Rotor r&&r.diameter()>0||m instanceof Mill||m instanceof LiquidPipe&&!m.isEmpty())&&BlockEntityRenderer.super.shouldRender(m,eye);
    }
    @Override public int getViewDistance(){return 128;}
    @Override public AABB getRenderBoundingBox(Machine m){
        if(m instanceof Mill)return new AABB(m.getBlockPos().relative(m.facing())).inflate(1);
        return m instanceof Rotor r?new AABB(m.getBlockPos().relative(r.facing())).inflate(r.diameter()*.5):new AABB(m.getBlockPos());
    }
    @Override public void extractRenderState(Machine m,State state,float partial,Vec3 eye,ModelFeatureRenderer.CrumblingOverlay damage){
        BlockEntityRenderer.super.extractRenderState(m,state,partial,eye,damage);
        state.mask=state.diameter=0;
        if(m instanceof Rotor r&&r.spec()!=null&&r.getLevel()!=null){
            state.diameter=r.diameter();state.facing=r.facing();
            state.lightCoords=LightCoordsUtil.getLightCoords(r.getLevel(),r.getBlockPos().relative(r.facing()));
            state.texture=textures.get(r.spec().id());
            state.angle=animations.computeIfAbsent(r,k->new Rotation()).advance(r,partial,r.speed()*(r.waterWheel?5:50));
        }else if(m instanceof Mill mill&&m.getLevel()!=null){
            state.diameter=2;state.facing=m.facing();
            state.lightCoords=LightCoordsUtil.getLightCoords(m.getLevel(),m.getBlockPos().relative(mill.facing()));
            state.texture=textures.get("rotor_iron");
            state.angle=animations.computeIfAbsent(m,k->new Rotation()).advance(m,partial,mill.degreesPerTick());
        }else if(m instanceof LiquidPipe){
            for(var side:DIRECTIONS)if(!m.getItem(side.ordinal()).isEmpty())state.mask|=1<<side.ordinal();
            state.tint=m.id.startsWith("steel")?0xff808080:0xffae5111;
        }
    }
    @Override public void submit(State s,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
        if(s.diameter>0){
            pose.pushPose();pose.translate(.5,.5,.5);
            switch(s.facing){
                case NORTH->pose.rotateDegrees(Axis.YP,-90);
                case SOUTH->pose.rotateDegrees(Axis.YP,90);
                case EAST->pose.rotateDegrees(Axis.YP,-180);
                case UP->pose.rotateDegrees(Axis.ZP,-90);
                case DOWN->pose.rotateDegrees(Axis.ZP,90);
                default->{}
            }
            pose.rotateDegrees(Axis.XP,s.angle);pose.translate(-.2,0,0);
            out.submitModel(models.get(s.diameter),Unit.INSTANCE,pose,s.texture,s.lightCoords,OverlayTexture.NO_OVERLAY,0);
            pose.popPose();
        }
        if(s.mask!=0)out.submitCustomGeometry(pose,RenderTypes.entitySolid(COVER),(p,b)->{
            for(var d:DIRECTIONS)if((s.mask&1<<d.ordinal())!=0)
                BoxFaces.box(p,b,s.lightCoords,s.tint,d==Direction.EAST?.9f:0,d==Direction.UP?.9f:0,d==Direction.SOUTH?.9f:0,
                    d==Direction.WEST?.1f:1,d==Direction.DOWN?.1f:1,d==Direction.NORTH?.1f:1);
        });
    }
}
