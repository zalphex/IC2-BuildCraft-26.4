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

final class ConstructionRenderer {
    private static final String[] BEAMS={"power_low","power_med","power_high","power_full"};
    static void collect(Drawing s,Construction m,float t){
        var origin=Vec3.atLowerCornerOf(m.getBlockPos());
        if(m instanceof Builder b)for(int i=1;i<b.path().size();i++){
            var from=Vec3.atCenterOf(b.path().get(i-1)).subtract(origin);
            var to=Vec3.atCenterOf(b.path().get(i)).subtract(origin);
            var step=to.subtract(from).normalize().scale(.1);
            s.beam("core/lasers/stripes_write_direction",from.add(step),to.subtract(step),.06211f,FULL,-1);
        }
        if(m.site()==null)return;
        if(!(m instanceof Filler f)||f.byMarker())SurveyRenderer.box(s,m.site(),origin,"core/lasers/stripes_write",true);
        var world=m.getLevel();
        for(var job:m.building()){
            var offset=m.flight(job,t);
            var position=BlockPos.containing(offset.add(origin));
            int light=LightCoordsUtil.getLightCoords(world,position);
            var cargo=job.cargo;
            var stacks=cargo.items();
            if(stacks.isEmpty()&&cargo.amount()>0)stacks=List.of(cargo.display());
            int count=stacks.size();
            for(int i=0;i<count;i++){
                var stack=stacks.get(i);if(stack.isEmpty())continue;
                var model=Drawing.item(m,stack);double dx=(i-(count-1)*.5)*.24;
                s.parts.add((pose,out)->{
                    pose.pushPose();pose.translate(offset);pose.translate(dx,0,0);pose.scale(.5f,.5f,.5f);
                    model.submit(pose,out,light,OverlayTexture.NO_OVERLAY,0);pose.popPose();
                });
            }
        }
        var anchor=m.robot(t);if(anchor==null)return;
        int light=LightCoordsUtil.getLightCoords(world,BlockPos.containing(anchor));
        var sprite=sprite("builders/robot");var at=anchor.subtract(origin);
        s.parts.add((pose,out)->{
            pose.pushPose();pose.translate(at);
            out.submitCustomGeometry(pose,RenderTypes.entityCutout(sprite.atlasLocation()),(p,b)->{
                for(var face:ALL){
                    int j=face.ordinal();float r=.25f;
                    BoxFaces.face(p,b,light,-1,face,-r,-r,-r,r,r,r,sprite.getU(j*.125f),sprite.getV0(),sprite.getU((j+1)*.125f),sprite.getV(.125f));
                }
            });
            pose.popPose();
        });
        var start=at.add(0,-.27,0);
        for(var job:m.cutting()){
            int scale=(int)Math.clamp(Math.round(job.fraction(1)*(BEAMS.length-1)),0,BEAMS.length-1);
            s.beam("core/lasers/"+BEAMS[scale],start,Vec3.atCenterOf(job.pos).subtract(origin),.0625f,FULL,-1);
        }
    }
}
