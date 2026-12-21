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


import net.minecraft.world.level.material.MapColor;

/** Original 10 x 8 display, four blocks per texel. Sampling is client-local. */
final class ZoneDisplay {
    private static final Map<ZonePlanner,ZoneDisplay> screens=new WeakHashMap<>();
    private Direction side;
    private long redrawAt;
    private int[] data;
    private void update(ZonePlanner planner){
        var level=planner.getLevel();var p=planner.getBlockPos();
        if(side==planner.facing()&&level.getGameTime()<redrawAt)return;
        side=planner.facing();redrawAt=level.getGameTime()+6000;
        var pixels=new int[80];
        var player=Minecraft.getInstance().player;
        int cap=ZoneMap.ceiling(level,player==null?p:player.blockPosition());
        for(int i=0;i<80;i++){
            int u=(i%10-5)*4,v=(i/10-4)*4;
            int x=p.getX()+switch(side){case WEST->v;case EAST->-v;default->u;};
            int z=p.getZ()+switch(side){case NORTH->v;case SOUTH->-v;default->u;};
            int rgb=0x101010;
            if(level.hasChunk(x>>4,z>>4)){
                int c=ZoneMap.sample(level.getChunk(x>>4,z>>4),x,z,cap);
                if((c&255)!=0)rgb=MapColor.byId(c&255).col;
            }else redrawAt=level.getGameTime()+100;
            pixels[i]=0xff000000|rgb;
        }
        data=pixels;
    }
    static void collect(Drawing state,ZonePlanner zone){
        var screen=screens.computeIfAbsent(zone,z->new ZoneDisplay());screen.update(zone);
        int[] pixels=screen.data;var face=screen.side;
        state.parts.add((pose,out)->{
            pose.pushPose();facing(pose,Direction.NORTH,face);
            out.submitCustomGeometry(pose,RenderTypes.entitySolid(WHITE),(p,b)->{
                for(int i=0;i<80;i++){
                    float x=.1875f+(i%10)/16f,y=.75f-(i/10)/16f;
                    BoxFaces.face(p,b,FULL,pixels[i],Direction.NORTH,x,y,-.001f,x+.0625f,y+.0625f,0,0,0,1,1);
                }
            });
            pose.popPose();
        });
    }
}
