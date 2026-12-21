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

/** The render thread only receives poses, sprites, resolved item models and immutable measurements. */
final class Drawing extends BlockEntityRenderState {
    static final int FULL=LightCoordsUtil.FULL_BRIGHT;
    static final Direction[] ALL=Direction.values();
    static final Identifier WHITE=Identifier.withDefaultNamespace("textures/block/white_concrete.png");
    static final int HORIZONTAL=60;
    interface Part { void draw(PoseStack pose,SubmitNodeCollector out); }
    final ArrayList<Part> parts=new ArrayList<>(4);
    static Identifier texture(String id){return key("textures/block/"+id+".png");}
    static TextureAtlasSprite sprite(String id){
        return Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(net.minecraft.data.AtlasIds.BLOCKS).getSprite(key("block/"+id));
    }
    static void turn(PoseStack pose,Direction from,Direction d){
        if(d==null||from==d)return;
        if(from==d.getOpposite())pose.rotateDegrees(from.getAxis().isVertical()?Axis.XP:Axis.YP,180);
        else if(from.getAxis()==Direction.Axis.Y)pose.rotateDegrees(d.getAxis()==Direction.Axis.X?Axis.ZP:Axis.XP,
              from.getStepY()*(d.getStepZ()-d.getStepX())*90);
        else if(d.getAxis()==Direction.Axis.Y)pose.rotateDegrees(from.getAxis()==Direction.Axis.X?Axis.ZP:Axis.XP,
              d.getStepY()*(from.getStepX()-from.getStepZ())*90);
        else pose.rotateDegrees(Axis.YP,from.getClockWise()==d?-90:90);
    }
    static void facing(PoseStack pose,Direction from,Direction d){
        pose.translate(.5,.5,.5);turn(pose,from,d);pose.translate(-.5,-.5,-.5);
    }
    static ItemStackRenderState item(Station origin,ItemStack stack){
        var resolved=new ItemStackRenderState();
        Minecraft.getInstance().getItemModelResolver().updateForTopItem(resolved,stack,ItemDisplayContext.NONE,
            origin.getLevel(),null,(int)origin.getBlockPos().asLong());
        return resolved;
    }
    static void surfaces(PoseStack.Pose p,VertexConsumer b,int light,int color,int mask,
                         float x,float y,float z,float X,float Y,float Z,float u,float v,float U,float V){
        for(var face:ALL)if((mask&1<<face.ordinal())!=0)
            BoxFaces.face(p,b,light,color,face,x,y,z,X,Y,Z,u,v,U,V);
    }
    static void solid(PoseStack pose,SubmitNodeCollector out,int light,int color,
                      float x,float y,float z,float X,float Y,float Z){
        out.submitCustomGeometry(pose,RenderTypes.entitySolid(WHITE),(p,b)->BoxFaces.box(p,b,light,color,x,y,z,X,Y,Z));
    }
    static void glow(PoseStack pose,SubmitNodeCollector out,int light,int color,float x,float y,float z){
        solid(pose,out,light,color,x-.03125f,y-.03125f,z-.03125f,x+.03125f,y+.03125f,z+.03125f);
    }
    record Liquid(TextureAtlasSprite sprite,int color,int light,boolean gas){
        void paint(PoseStack pose,SubmitNodeCollector out,float x,float y,float z,float X,float Y,float Z,float fraction){
            if(fraction<=0)return;
            float amount=Math.clamp(fraction,0,1)*(Y-y);
            box(pose,out,x,gas?Y-amount:y,z,X,gas?Y:y+amount,Z,63,0);
        }
        void box(PoseStack pose,SubmitNodeCollector out,float x,float y,float z,float X,float Y,float Z,int mask,float shift){
            if(X<=x||Y<=y||Z<=z)return;
            out.submitCustomGeometry(pose,RenderTypes.entityTranslucentCull(sprite.atlasLocation()),(p,b)->{
                for(var face:ALL)if((mask&(1<<face.ordinal()))!=0){
                    float u=face.getAxis()==Direction.Axis.X?z:x,U=face.getAxis()==Direction.Axis.X?Z:X;
                    float v=face.getAxis().isVertical()?z:1-Y,V=face.getAxis().isVertical()?Z:1-y;
                    BoxFaces.face(p,b,light,color,face,x,y,z,X,Y,Z,sprite.getU(u+shift),sprite.getV(v),sprite.getU(U+shift),sprite.getV(V));
                }
            });
        }
    }
    Liquid liquid(Station origin,String id){
        if(id==null||id.isEmpty())return null;
        var fluid=BuiltInRegistries.FLUID.getValue(Identifier.parse(id)).defaultFluidState();
        if(fluid.isEmpty())return null;
        return liquid(fluid,(net.minecraft.client.renderer.block.BlockAndTintGetter)origin.getLevel(),origin.getBlockPos(),lightCoords);
    }
    static Liquid liquid(net.minecraft.world.level.material.FluidState fluid,net.minecraft.client.renderer.block.BlockAndTintGetter world,
                         BlockPos pos,int lighting){
        var model=Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(fluid);
        int color=model.fluidTintSource()==null?-1:model.fluidTintSource().colorInWorld(fluid,fluid.createLegacyBlock(),world,pos);
        int light=LightCoordsUtil.lightCoordsWithEmission(lighting,fluid.getType().getLightEmission());
        String id=BuiltInRegistries.FLUID.getKey(fluid.getType()).toString();
        return new Liquid(model.stillMaterial().sprite(),color|0xff000000,light,Tank.gaseous(id));
    }
    void tank(Station m,int slot,Direction facing,float x,float y,float z,float X,float Y,float Z){
        var tank=m.tank(slot);
        var liq=liquid(m,tank.fluid());
        if(liq==null)return;
        float frac=tank.amount()/(float)tank.capacity();
        parts.add((pose,out)->{
            pose.pushPose();facing(pose,Direction.WEST,facing);
            liq.paint(pose,out,x,y,z,X,Y,Z,frac);
            pose.popPose();
        });
    }
    void beam(String path,Vec3 start,Vec3 end,float radius,int light,int color){
        var vec=end.subtract(start);
        float len=(float)vec.length();
        if(len<.0001f)return;
        var sprite=sprite(path);
        var rot=new Quaternionf().rotationTo(0,0,1,(float)vec.x,(float)vec.y,(float)vec.z);
        parts.add((pose,out)->{
            pose.pushPose();pose.translate(start);pose.rotate(rot);
            out.submitCustomGeometry(pose,RenderTypes.entityCutout(sprite.atlasLocation()),(p,b)->{
                for(float s=0;s<len;s++){
                    float e=Math.min(s+1,len);
                    int mask=51|(s==0?4:0)|(e==len?8:0);
                    surfaces(p,b,light,color,mask,-radius,-radius,s,radius,radius,e,sprite.getU0(),sprite.getV0(),sprite.getU(e-s),sprite.getV1());
                }
            });
            pose.popPose();
        });
    }
}
