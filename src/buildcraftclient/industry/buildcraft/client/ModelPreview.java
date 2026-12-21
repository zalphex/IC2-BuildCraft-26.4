package industry.buildcraft.client;


import industry.buildcraft.*;
import java.util.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.*;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** A rotating, depth-tested 3D assembly in the native 26.4 GUI render pass. */
final class ModelPreview extends PictureInPictureRenderer<ModelPreview.View> {
    private record Model(BlockModelRenderState block,ItemStackRenderState item,Drawing.Liquid fluid,float height){
        static Model pipe(Duct pipe,Map<BlockPos,BlockEntity> tiles){
            var block=Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(pipe.getBlockState());
            if(!(block instanceof PipeModel model))return create(pipe.getBlockState());
            var target=new BlockModelRenderState();
            model.preview(pipe,tiles,target.setupModel(new org.joml.Matrix4f(),true));
            return new Model(target,null,null,0);
        }
        static Model create(BlockState state){
            var mc=Minecraft.getInstance();
            if(state.getBlock() instanceof LiquidBlock){
                var contents=state.getFluidState();
                if(!contents.isEmpty()){
                    var liquid=Drawing.liquid(contents,mc.level,mc.player.blockPosition(),Drawing.FULL);
                    return new Model(null,null,liquid,contents.getOwnHeight());
                }
            }
            if(state.getRenderShape()!=RenderShape.MODEL&&state.getBlock().asItem()!=Items.AIR){
                var item=new ItemStackRenderState();
                mc.getItemModelResolver().updateForTopItem(item,new ItemStack(state.getBlock()),ItemDisplayContext.NONE,mc.level,null,13);
                return new Model(null,item,null,0);
            }
            var block=new BlockModelRenderState();
            mc.getBlockModelResolver().update(block,state,BlockDisplayContext.create());
            return new Model(block,null,null,0);
        }
        void submit(PoseStack pose,SubmitNodeCollector out,int faces){
            if(fluid!=null){
                float fill=(faces&2)!=0?height:1;
                fluid.box(pose,out,0,fluid.gas()?1-fill:0,0,1,fluid.gas()?1:fill,1,faces,0);
            }else if(block!=null)block.submitMultiLayer(pose,out,Drawing.FULL,OverlayTexture.NO_OVERLAY,0);
            else{pose.translate(.5,.5,.5);item.submit(pose,out,Drawing.FULL,OverlayTexture.NO_OVERLAY,0);}
        }
    }
    private record Cell(BlockPos pos,Model model,int faces){
        static Cell capture(Snapshot plan,BlockPos pos,BlockState block,Model model){
            int faces=63;
            if(model.fluid!=null){
                for(var side:Drawing.ALL){
                    var near=plan.at(pos.relative(side)).state().getFluidState();
                    if(near.getType()==block.getFluidState().getType())faces&=~(1<<side.ordinal());
                }
            }
            return new Cell(pos,model,faces);
        }
    }
    /** Once per plan, bake each allowed fixture without ever inserting an entity in the client world. */
    private record Figure(Vec3 point,EntityRenderState state,EntityRenderDispatcher dispatcher){
        static Figure capture(Fixture source){
            var mc=Minecraft.getInstance();
            var entity=source.preview(mc.level,mc.player.blockPosition());
            if(entity==null)return null;
            var dispatch=mc.getEntityRenderDispatcher();
            var view=dispatch.getRenderer(entity).createRenderState(entity,1);
            view.nameTag=null;view.lightCoords=Drawing.FULL;view.shadowPieces.clear();
            if(view instanceof PaintingRenderState painting)Arrays.fill(painting.lightCoordsPerBlock,Drawing.FULL);
            if(view instanceof ItemFrameRenderState frame)frame.rotation=source.rotation();
            return new Figure(source.relativePosition(),view,dispatch);
        }
        void submit(PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
            dispatcher.submit(state,camera,point.x,point.y,point.z,pose,out);
        }
    }
    private record Tile(BlockEntityRenderState view,BlockEntityRenderDispatcher dispatcher){
        static List<Tile> bake(List<Cell> visible,java.util.function.Function<BlockPos,Stamp> stamp){
            var mc=Minecraft.getInstance();
            var dispatch=mc.getBlockEntityRenderDispatcher();
            var tiles=new HashMap<BlockPos,BlockEntity>();
            for(var c:visible){
                var pos=c.pos;var data=stamp.apply(pos);
                if(!data.state().hasBlockEntity())continue;
                var tile=data.preview(mc.level,pos);
                if(tile!=null)tiles.put(pos,tile);
            }
            if(tiles.isEmpty())return List.of();
            for(var tile:tiles.values())if(tile instanceof Duct pipe)pipe.preview(tiles,p->stamp.apply(p).state());
            var instances=new ArrayList<Tile>();
            var iterator=visible.listIterator();
            while(iterator.hasNext()){
                var c=iterator.next();
                var tile=tiles.get(c.pos);
                if(tile==null)continue;
                if(tile instanceof Duct pipe){
                    iterator.set(new Cell(c.pos,Model.pipe(pipe,tiles),63));
                    if(!PipeRenderer.dynamic(pipe))continue;
                }
                var renderer=dispatch.getRenderer(tile);
                if(renderer==null)continue;
                tile.setLevel(mc.level);
                var view=renderer.createRenderState();
                renderer.extractRenderState(tile,view,0,Vec3.atCenterOf(c.pos).add(0,0,3),null);
                view.lightCoords=Drawing.FULL;
                instances.add(new Tile(view,dispatch));
                if(!(tile instanceof Duct)&&tile.getBlockState().getRenderShape()!=RenderShape.MODEL)iterator.remove();
            }
            return List.copyOf(instances);
        }
        void submit(PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
            pose.pushPose();pose.translate(Vec3.atLowerCornerOf(view.blockPos));
            dispatcher.submit(view,pose,out,camera);pose.popPose();
        }
    }
    static final class Scene {
        final Area box;
        final List<Cell> cells;
        final List<Figure> figures;
        final List<Tile> tiles;
        final PlanMesh mesh;
        Scene(Stamp single){
            box=new Area(BlockPos.ZERO,BlockPos.ZERO);mesh=new PlanMesh(box);
            var view=new ArrayList<>(List.of(new Cell(BlockPos.ZERO,Model.create(single.state()),63)));
            tiles=Tile.bake(view,p->p.equals(BlockPos.ZERO)?single:Stamp.AIR);
            cells=List.copyOf(view);
            figures=List.of();
        }
        Scene(Snapshot s){
            box=s.local;
            var cache=new IdentityHashMap<BlockState,Model>();
            var result=new ArrayList<Cell>();
            mesh=new PlanMesh(box);
            s.surfaces((n,st,faces)->{
                if(mesh.add(st,n,faces))return;
                var cell=Cell.capture(s,s.position(n),st,cache.computeIfAbsent(st,Model::create));
                if(cell.faces!=0)result.add(cell);
            });
            tiles=!s.template&&Math.max(box.width(),Math.max(box.depth(),box.height()))<32?Tile.bake(result,s::at):List.of();
            cells=List.copyOf(result);
            figures=s.fixtures().stream().map(Figure::capture).filter(Objects::nonNull).toList();
        }
        void draw(GuiGraphicsExtractor g,int x,int y,int w,int h){
            double diagonal=Math.hypot(box.width(),box.depth());
            float scale=(float)Math.min((w-10)/diagonal,(h-10)/(box.height()+diagonal*.36));
            var clip=g.peekScissorStack();
            g.submitPictureInPictureRenderState(new View(x,y,x+w,y+h,scale,clip,
                PictureInPictureRenderState.getBounds(x,y,x+w,y+h,clip),this,(float)((System.nanoTime()/1000000L)%3600)*.1f));
        }
    }
    record View(int x0,int y0,int x1,int y1,float scale,ScreenRectangle scissorArea,ScreenRectangle bounds,Scene model,float angle)
        implements PictureInPictureRenderState{}
    @Override public Class<View> getRenderStateClass(){return View.class;}
    @Override protected String getTextureLabel(){return "BuildCraft blueprint";}
    @Override protected float getTranslateY(int height,int guiScale){return height*.5f;}
    @Override protected void renderToTexture(View v,PoseStack pose,SubmitNodeCollector out){
        var box=v.model.box;
        pose.pushPose();pose.rotate(Axis.XP.rotationDegrees(200));pose.rotate(Axis.YP.rotationDegrees(v.angle));
        pose.translate(-box.width()*.5,-box.height()*.5,-box.depth()*.5);
        v.model.mesh.submit(pose,out);
        for(var cell:v.model.cells){
            var p=cell.pos;
            pose.pushPose();pose.translate(p.getX(),p.getY(),p.getZ());cell.model.submit(pose,out,cell.faces);pose.popPose();
        }
        if(!v.model.figures.isEmpty()||!v.model.tiles.isEmpty()){
            var camera=new CameraRenderState();
            for(var tile:v.model.tiles)tile.submit(pose,out,camera);
            for(var fig:v.model.figures)fig.submit(pose,out,camera);
        }
        pose.popPose();
    }
}
