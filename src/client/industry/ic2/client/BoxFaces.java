package industry.ic2.client;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;

/** Tiled cuboid faces with the same axis conventions as block models. */
public final class BoxFaces {
    private BoxFaces(){}
    public static void vertex(PoseStack.Pose p,VertexConsumer b,int light,int color,Direction face,float x,float y,float z,float u,float v){
        b.addVertex(p,x,y,z).setColor(color).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
            .setNormal(p,face.getStepX(),face.getStepY(),face.getStepZ());
    }
    public static void box(PoseStack.Pose p,VertexConsumer b,int light,int color,
            float x,float y,float z,float X,float Y,float Z){
        face(p,b,light,color,Direction.NORTH,x,y,z,X,Y,Z,1-X,1-Y,1-x,1-y);
        face(p,b,light,color,Direction.SOUTH,x,y,z,X,Y,Z,x,1-Y,X,1-y);
        face(p,b,light,color,Direction.EAST,x,y,z,X,Y,Z,1-Z,1-Y,1-z,1-y);
        face(p,b,light,color,Direction.WEST,x,y,z,X,Y,Z,z,1-Y,Z,1-y);
        face(p,b,light,color,Direction.UP,x,y,z,X,Y,Z,x,z,X,Z);
        face(p,b,light,color,Direction.DOWN,x,y,z,X,Y,Z,x,1-Z,X,1-z);
    }
    public static void face(PoseStack.Pose p,VertexConsumer b,int light,int color,Direction d,float x,float y,float z,float X,float Y,float Z,float u,float v,float U,float V){
        switch(d){
            case NORTH->{
                vertex(p,b,light,color,d,X,Y,z,u,v);vertex(p,b,light,color,d,X,y,z,u,V);
                vertex(p,b,light,color,d,x,y,z,U,V);vertex(p,b,light,color,d,x,Y,z,U,v);
            }
            case SOUTH->{
                vertex(p,b,light,color,d,x,Y,Z,u,v);vertex(p,b,light,color,d,x,y,Z,u,V);
                vertex(p,b,light,color,d,X,y,Z,U,V);vertex(p,b,light,color,d,X,Y,Z,U,v);
            }
            case EAST->{
                vertex(p,b,light,color,d,X,Y,Z,u,v);vertex(p,b,light,color,d,X,y,Z,u,V);
                vertex(p,b,light,color,d,X,y,z,U,V);vertex(p,b,light,color,d,X,Y,z,U,v);
            }
            case WEST->{
                vertex(p,b,light,color,d,x,Y,z,u,v);vertex(p,b,light,color,d,x,y,z,u,V);
                vertex(p,b,light,color,d,x,y,Z,U,V);vertex(p,b,light,color,d,x,Y,Z,U,v);
            }
            case UP->{
                vertex(p,b,light,color,d,x,Y,z,u,v);vertex(p,b,light,color,d,x,Y,Z,u,V);
                vertex(p,b,light,color,d,X,Y,Z,U,V);vertex(p,b,light,color,d,X,Y,z,U,v);
            }
            case DOWN->{
                vertex(p,b,light,color,d,x,y,Z,u,v);vertex(p,b,light,color,d,x,y,z,u,V);
                vertex(p,b,light,color,d,X,y,z,U,V);vertex(p,b,light,color,d,X,y,Z,U,v);
            }
        }
    }
}
