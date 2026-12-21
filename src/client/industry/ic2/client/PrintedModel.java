package industry.ic2.client;

import java.util.*;
import industry.ic2.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.*;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.DelegateBlockStateModel;
import net.neoforged.neoforge.client.model.quad.BakedColors;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** Copies the individual layers of a sampled face. Geometry is compiled into the section mesh, including AO and tint. */
final class PrintedModel extends DelegateBlockStateModel {
    private final Map<BlockState,BlockStateModel> sources;
    private PrintedModel(BlockStateModel base,Map<BlockState,BlockStateModel> sources){super(base);this.sources=sources;}
    static void bake(ModelEvent.ModifyBakingResult event){
        var models=event.getBakingResult().blockStateModels();
        var copy=new IdentityHashMap<>(models);
        models.replaceAll((state,model)->state.getBlock() instanceof Obscuration.Wall||state.getBlock() instanceof Obscuration.Coating?
            new PrintedModel(model,copy):model);
    }
    private static boolean full(BakedQuad q,Direction face){
        if(q.direction()!=face||q.materialInfo().layer()==ChunkSectionLayer.TRANSLUCENT)return false;
        int seen=0;
        for(int i=0;i<4;i++){
            var p=q.position(i);
            float a=face.getAxis()==Direction.Axis.X?p.z():p.x();
            float b=face.getAxis()==Direction.Axis.Y?p.z():p.y();
            double c=face.getAxis().choose(p.x(),p.y(),p.z());
            if(Math.abs(c-(face.getAxisDirection()==Direction.AxisDirection.POSITIVE?1:0))>.0001f||
                Math.abs(a-Math.round(a))>.0001f||Math.abs(b-Math.round(b))>.0001f||a<0||b<0||a>1||b>1)return false;
            seen|=1<<(Math.round(a)+2*Math.round(b));
        }
        return seen==15;
    }
    static List<BakedQuad> quads(BlockStateModel model,Direction face){
        var result=new ArrayList<BakedQuad>();
        var parts=new ArrayList<BlockStateModelPart>();
        model.collectParts(RandomSource.create(0),parts);
        for(var part:parts)for(var q:part.getQuads(face))if(full(q,face)&&result.size()<32)result.add(q);
        return result;
    }
    static boolean scan(UseOnContext ctx){
        if(!(ctx.getLevel() instanceof BlockAndTintGetter world))return false;
        var state=ctx.getLevel().getBlockState(ctx.getClickedPos());
        var mc=Minecraft.getInstance();var stack=ctx.getItemInHand();
        var parts=quads(mc.getModelManager().getBlockStateModelSet().get(state),ctx.getClickedFace());
        if(parts.isEmpty())return false;
        var tints=new ArrayList<Integer>(parts.size());
        for(var q:parts){
            int index=q.materialInfo().tintIndex();
            int rgb=index<0?-1:mc.getBlockColors().getTintSource(state,index).colorInWorld(state,world,ctx.getClickedPos());
            tints.add(rgb|0xff000000);
        }
        var sample=new Obscuration.Sample(state,ctx.getClickedFace(),tints);
        if(sample.equals(Obscuration.sample(stack)))return false;
        ClientPacketDistributor.sendToServer(new Obscuration.Scan(ctx.getClickedPos(),ctx.getClickedFace(),ctx.getHand()==InteractionHand.OFF_HAND,tints));
        return true;
    }
    private static BakedQuad copy(BakedQuad source,BakedQuad overlay,int color){
        var m=source.materialInfo();var d=overlay.direction();
        var material=new BakedQuad.MaterialInfo(m.sprite(),m.layer(),m.itemRenderType(),m.itemGlintRenderType(),
            m.itemGlintSpecialRenderType(),-1,d,m.lightEmission(),m.ambientOcclusion());
        return new BakedQuad(overlay.position0(),overlay.position1(),overlay.position2(),overlay.position3(),
            source.packedUV0(),source.packedUV1(),source.packedUV2(),source.packedUV3(),d,material,overlay.bakedNormals(),BakedColors.of(color));
    }
    private record Layer(BlockStateModelPart base,Map<Direction,List<BakedQuad>> replacement,int materialFlags) implements BlockStateModelPart{
        @Override public List<BakedQuad> getQuads(Direction face){return face!=null&&replacement.containsKey(face)?replacement.get(face):base.getQuads(face);}
        @Override public boolean useAmbientOcclusion(){return base.useAmbientOcclusion();}
        @Override public Material.Baked particleMaterial(){return base.particleMaterial();}
    }
    @Override public void collectParts(BlockAndTintGetter level,BlockPos pos,BlockState state,RandomSource random,List<BlockStateModelPart> parts){
        int start=parts.size();super.collectParts(level,pos,state,random,parts);
        var map=level.getModelData(pos).get(Obscuration.FACES);
        if(map==null||map.isEmpty())return;
        for(int i=start;i<parts.size();i++){
            var part=parts.get(i);var faces=new EnumMap<Direction,List<BakedQuad>>(Direction.class);
            int flags=part.materialFlags();
            for(var entry:map.entrySet()){
                var face=entry.getKey();var sample=entry.getValue();
                var source=sources.get(sample.state());
                if(source==null||part.getQuads(face).isEmpty())continue;
                var overlay=part.getQuads(face).getFirst();var replacements=new ArrayList<BakedQuad>();
                for(var q:quads(source,sample.face())){
                    int tint=sample.tints().size()>replacements.size()?sample.tints().get(replacements.size()):-1;
                    replacements.add(copy(q,overlay,tint));flags|=q.materialInfo().flags();
                }
                if(!replacements.isEmpty())faces.put(face,List.copyOf(replacements));
            }
            if(!faces.isEmpty())parts.set(i,new Layer(part,faces,flags));
        }
    }
    @Override public int materialFlags(BlockAndTintGetter level,BlockPos pos,BlockState state){
        int flags=super.materialFlags(level,pos,state);
        var faces=level.getModelData(pos).get(Obscuration.FACES);
        if(faces!=null)for(var sample:faces.values()){
            var base=sources.get(sample.state());
            if(base!=null)flags|=base.materialFlags();
        }
        return flags;
    }
}
