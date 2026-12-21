package industry.buildcraft.client;

import java.util.*;
import com.mojang.blaze3d.vertex.*;
import industry.buildcraft.*;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.*;
import net.minecraft.client.renderer.rendertype.*;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** Retain one packed cell index per exposed model part. The renderer reuses geometry across
 * the entire plan, preserving wall outlines and the palette at any displayed scale. */
final class PlanMesh {
    private final int width,height;
    private final Map<BlockState,Shape> shapes=new IdentityHashMap<>();
    private final Map<RenderType,List<Part>> layers=new LinkedHashMap<>();
    private int blocks;
    private long quads;

    private record Face(BakedQuad quad,int color){}
    private static final class Part {
        final ArrayList<Face> faces=new ArrayList<>(1);
        final IntArrayList positions=new IntArrayList(8);
    }
    private final class Shape {
        final List<List<Part>> sides=new ArrayList<>(7);
        boolean empty=true;
        Shape(BlockState state){
            var mc=Minecraft.getInstance();
            var models=mc.getModelManager().getBlockStateModelSet();
            var model=models.get(state);
            if(model==models.missingModel())return;
            var pieces=new ArrayList<BlockStateModelPart>(2);
            model.collectParts(RandomSource.create(42),pieces);
            var tints=mc.getBlockColors().getTintSources(state);
            for(int i=0;i<7;i++){
                Direction d=i==6?null:Drawing.ALL[i];
                var byLayer=new LinkedHashMap<RenderType,Part>();
                for(var piece:pieces)for(var quad:piece.getQuads(d)){
                    var material=quad.materialInfo();
                    var sheet=material.sprite().atlasLocation();
                    var type=material.layer().translucent()?RenderTypes.entityTranslucentCull(sheet):RenderTypes.entityCutout(sheet);
                    int index=material.tintIndex();
                    int color=index>=0&&index<tints.size()?0xff000000|tints.get(index).color(state):-1;
                    var part=byLayer.computeIfAbsent(type,k->{
                        var out=new Part();layers.computeIfAbsent(k,key->new ArrayList<>()).add(out);return out;
                    });
                    part.faces.add(new Face(quad,color));empty=false;
                }
                sides.add(List.copyOf(byLayer.values()));
            }
        }
        void add(int pos,int faces){
            for(int i=0;i<7;i++)if(i==6||(faces&1<<i)!=0){
                for(var part:sides.get(i)){part.positions.add(pos);quads+=part.faces.size();}
            }
        }
    }
    PlanMesh(Area box){width=box.width();height=box.height();}
    boolean add(BlockState state,int pos,int mask){
        if(state.getRenderShape()!=RenderShape.MODEL||state.hasBlockEntity()||state.getBlock() instanceof LiquidBlock)return false;
        var shape=shapes.computeIfAbsent(state,Shape::new);
        if(shape.empty)return false;
        shape.add(pos,mask);
        blocks++;
        return true;
    }
    void submit(PoseStack pose,SubmitNodeCollector out){
        layers.forEach((type,parts)->out.submitCustomGeometry(pose,type,(base,consumer)->{
            var at=base.copy();
            var style=new QuadInstance();
            for(var part:parts){
                var points=part.positions;
                for(int i=0;i<points.size();i++){
                    int n=points.getInt(i),rest=n/width;
                    at.set(base);
                    at.translate(n%width,rest%height,rest/height);
                    for(int j=0;j<part.faces.size();j++){
                        var face=part.faces.get(j);
                        style.setColor(face.color);
                        consumer.putBakedQuad(at,face.quad,style);
                    }
                }
            }
        }));
    }
}
