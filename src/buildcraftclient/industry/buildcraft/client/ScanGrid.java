package industry.buildcraft.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.*;
import com.mojang.renderpearl.api.pipeline.*;
import industry.buildcraft.*;
import java.util.ArrayList;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.rendertype.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import static industry.buildcraft.BuildCraft.key;

/** One tiled quad per visible grid plane. The reciprocal slab test emulates BuildCraft's
 * per-volume stencil without clearing the main framebuffer or touching another renderer. */
final class ScanGrid {
    private record Settings(OitStage stage){}
    static void register(RegisterRenderPipelinesEvent event){
        event.registerDynamicPipelines((registry,ctx)->registry.registerOit(ScanGrid::pipeline));
    }
    private static RenderPipeline pipeline(OitStage stage){
        return RenderPipelines.dynamicPipeline(new Settings(stage),key("architect_scan"),settings->{
            var shader=key("core/architect_scan");
            var builder=RenderPipeline.builder()
                .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                .withVertexShader(shader).withFragmentShader(shader)
                .withVertexBinding(0,DefaultVertexFormat.ENTITY_GLINT_SPECIAL)
                .withPrimitiveTopology(PrimitiveTopology.QUADS).withCull(false);
            return RenderPipelines.finishDynamicPipeline(builder,key("architect_scan"),true,settings.stage,
                b->b.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                    .withDepthStencilState(new DepthStencilState(DepthStencilState.DEFAULT.depthTest(),false)));
        });
    }
    private static class Layer {
        static final RenderType GRID=RenderType.create("buildcraft_architect_scan",RenderSetup.builder(ScanGrid::pipeline)
            .withTexture("Sampler0",key("textures/block/builders/scan.png")).sortOnUpload().createRenderSetup());
    }
    private record Piece(Area region,int alpha){}
    static void collect(Drawing state,Architect table,Vec3 eye){
        var box=table.box();
        if(box==null)return;
        var origin=Vec3.atLowerCornerOf(table.getBlockPos());
        if(table.byMarker())SurveyRenderer.box(state,box,origin,"core/lasers/stripes_read",true);
        var passes=table.scans();
        if(passes.isEmpty())return;
        var local=box.move(table.getBlockPos().multiply(-1));
        var camera=eye.subtract(origin);
        long now=table.getLevel().getGameTime();
        var pieces=new ArrayList<Piece>(passes.size()*3);
        for(var pass:passes){
            int alpha=pass.opacity(now);
            if(alpha!=0)pass.cuboids(local,p->pieces.add(new Piece(p,alpha)));
        }
        var grid=new ScanGrid(camera,local,ClientOptions.stencil.get());
        state.parts.add((pose,out)->out.submitCustomGeometry(pose,Layer.GRID,(p,b)->{
            for(var part:pieces)grid.planes(p,b,part);
        }));
    }
    private final Vec3 eye;
    private final double invX,invY,invZ;
    private ScanGrid(Vec3 eye,Area volume,boolean clipping){
        this.eye=eye;
        var bounds=volume.bounds().inflate(.01);
        invX=clipping?inverse(eye.x,bounds.minX,bounds.maxX):0;
        invY=clipping?inverse(eye.y,bounds.minY,bounds.maxY):0;
        invZ=clipping?inverse(eye.z,bounds.minZ,bounds.maxZ):0;
    }
    private static double inverse(double pos,double min,double max){
        return pos<min?1/(min-pos):pos>max?1/(max-pos):0;
    }
    private static float ratio(double offset,double factor){
        return factor==0?1e8f:(float)Math.min(1e8,offset*factor);
    }
    private void vertex(PoseStack.Pose pose,VertexConsumer b,int alpha,int x,int y,int z,int u,int v){
        int rx=Float.floatToIntBits(ratio(x-eye.x,invX)),ry=Float.floatToIntBits(ratio(y-eye.y,invY));
        b.addVertex(pose,x,y,z).setColor(255,255,255,alpha).setUv(u,v)
            .setUv1((short)rx,(short)(rx>>>16)).setUv2((short)ry,(short)(ry>>>16))
            .setUv3(ratio(z-eye.z,invZ),0).setNormal(0,1,0);
    }
    private void planes(PoseStack.Pose p,VertexConsumer b,Piece part){
        var a=part.region.min();var e=part.region.max();
        int x=a.getX(),y=a.getY(),z=a.getZ(),X=e.getX()+1,Y=e.getY()+1,Z=e.getZ()+1,c=part.alpha;
        for(int i=x;i<X;i++){
            if(eye.x>=i&&eye.x<i+1)continue;
            int k=eye.x<i?i:i+1;
            vertex(p,b,c,k,y,z,0,Y-y);vertex(p,b,c,k,Y,z,0,0);
            vertex(p,b,c,k,Y,Z,Z-z,0);vertex(p,b,c,k,y,Z,Z-z,Y-y);
        }
        for(int j=y;j<Y;j++){
            if(eye.y>=j&&eye.y<j+1)continue;
            int k=eye.y<j?j:j+1;
            vertex(p,b,c,x,k,z,0,0);vertex(p,b,c,X,k,z,X-x,0);
            vertex(p,b,c,X,k,Z,X-x,Z-z);vertex(p,b,c,x,k,Z,0,Z-z);
        }
        for(int t=z;t<Z;t++){
            if(eye.z>=t&&eye.z<t+1)continue;
            int k=eye.z<t?t:t+1;
            vertex(p,b,c,x,y,k,0,Y-y);vertex(p,b,c,x,Y,k,0,0);
            vertex(p,b,c,X,Y,k,X-x,0);vertex(p,b,c,X,y,k,X-x,Y-y);
        }
    }
}
