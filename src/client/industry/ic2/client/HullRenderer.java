package industry.ic2.client;

import com.mojang.blaze3d.vertex.PoseStack;
import industry.ic2.IndustrialBoat.Hull;
import net.minecraft.client.model.*;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.object.boat.BoatModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.state.BoatRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.tags.FluidTags;

final class HullRenderer extends AbstractBoatRenderer {
    private final BoatModel hull;
    private final Model.Simple water,deck;
    private static final class State extends BoatRenderState {
        boolean onLava;
    }
    HullRenderer(EntityRendererProvider.Context context,Hull variant){
        super(context,Identifier.parse("ic2:textures/models/boat_"+variant.material+".png"));
        hull=new BoatModel(context.bakeLayer(ModelLayers.OAK_BOAT));
        deck=variant==Hull.ELECTRIC?new Model.Simple(context.bakeLayer(ModelLayers.OAK_BOAT).getChild("bottom"),RenderTypes::entityCutout):null;
        water=new Model.Simple(context.bakeLayer(ModelLayers.BOAT_WATER_PATCH),t->RenderTypes.waterMask());
    }
    @Override public BoatRenderState createRenderState(){return new State();}
    @Override public void extractRenderState(AbstractBoat boat,BoatRenderState state,float partial){
        super.extractRenderState(boat,state,partial);
        ((State)state).onLava=deck!=null&&!state.isUnderWater&&boat.level().getFluidState(boat.blockPosition()).is(FluidTags.LAVA);
    }
    @Override protected BoatModel model(){return hull;}
    @Override protected void submitTypeAdditions(BoatRenderState state,PoseStack pose,SubmitNodeCollector out,int light){
        if(((State)state).onLava){
            // Opaque lava is drawn before boat masks. Use the hull's own bottom texture
            // as a one-pixel deck just above the draft, inside the four rails.
            pose.pushPose();
            pose.translate(0,-.109375F,0);
            pose.scale(1,1F/3F,1);
            out.submitModel(deck,Unit.INSTANCE,pose,texture,light,OverlayTexture.NO_OVERLAY,state.outlineColor);
            pose.popPose();
        }else if(!state.isUnderWater)out.submitModel(water,Unit.INSTANCE,pose,texture,light,OverlayTexture.NO_OVERLAY,state.outlineColor);
    }
}
