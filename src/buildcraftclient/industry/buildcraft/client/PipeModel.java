package industry.buildcraft.client;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import industry.buildcraft.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.DelegateBlockStateModel;
import net.neoforged.neoforge.client.model.quad.*;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Each straight arm, elbow and junction reuses the same six families of inside/outside faces. */
final class PipeModel extends DelegateBlockStateModel {
    static final int[] LIGHT={15000804,15366197,14238662,6728447,16767260,3790126,14250393,8026746,10528679,2725785,8271039,2437523,8998957,32526,12462887,1578004};
    private static final int[][] TURNS={{2,0,3,3},{0,2,1,1},{2,0,0,2},{0,2,2,0},{3,3,0,2},{1,1,2,0}};
    private static final float[][] UV={{.25f,0,.75f,.25f},{.25f,.75f,.75f,1},{0,.25f,.25f,.75f},{.75f,.25f,1,.75f},{.25f,.25f,.75f,.75f}};
    private static final Direction[] SIDES=Direction.values();
    private record Piece(String texture,Direction side,boolean arm,int tint,boolean border){}
    private final Cache cache;
    private final Duct.Spec spec;
    private final int connected;
    private final String base;
    private final boolean wood,sort,limit;
    private static final class Cache {
        final SpriteLoader.Preparations atlas;
        final Map<Piece,Part> parts=new ConcurrentHashMap<>();
        final Map<Direction,Part> nozzles=new ConcurrentHashMap<>();
        Cache(ModelEvent.ModifyBakingResult e){
            atlas=e.getBlockAtlasPreparations();
        }
        Part piece(Piece key){return parts.computeIfAbsent(key,this::make);}
        private Part make(Piece key){
            var sprite=atlas.getSprite(BuildCraft.key("block/transport/pipes/"+key.texture));
            if(sprite==null)throw new IllegalStateException("Absent BuildCraft pipe texture "+key.texture);
            boolean stained=key.tint>=0&&!key.border;
            var surface=new Material.Baked(sprite,stained);
            var side=key.side;boolean arm=key.arm;
            float dx=side.getStepX()*.375f,dy=side.getStepY()*.375f,dz=side.getStepZ()*.375f;
            float x=.5f+(arm?dx:0),y=.5f+(arm?dy:0),z=.5f+(arm?dz:0);
            float rx=arm&&dx!=0?.125f:.25f,ry=arm&&dy!=0?.125f:.25f,rz=arm&&dz!=0?.125f:.25f;
            var bound=new AABB(x-rx,y-ry,z-rz,x+rx,y+ry,z+rz);
            var output=new ArrayList<BakedQuad>(arm?8:2);
            int i=0;
            for(var face:SIDES){
                if(arm?face.getAxis()==side.getAxis():side!=face)continue;
                int turn=arm?TURNS[side.ordinal()][i]:0;
                float[] uv=UV[arm?i:4];
                int tint=key.tint<0?-1:0xff000000|LIGHT[key.tint];
                var vertices=points(bound,face,stained?-.01f:key.border?.0002f:0);
                boolean normal=straight(face);
                long[] coords=new long[4];
                for(int j=0;j<4;j++){
                    int k=normal?(j+turn)&3:3-((j+turn)&3);
                    float u=uv[k<2?0:2],v=uv[k==1||k==2?3:1];
                    coords[j]=UVPair.pack(sprite.getU(u),sprite.getV(v));
                }
                for(int back=0;back<2;back++){
                    int c=back==0||stained?tint:dim(tint);
                    var dir=back==0?face:face.getOpposite();
                    var material=BakedQuad.MaterialInfo.of(surface,sprite.transparency(),-1,dir,0);
                    int a=back==0?0:3,b=3-a,da=back==0?1:-1;
                    output.add(new BakedQuad(vertices[a],vertices[a+da],vertices[b-da],vertices[b],
                        coords[a],coords[a+da],coords[b-da],coords[b],dir,material,BakedNormals.UNSPECIFIED,BakedColors.of(c)));
                }
                i++;
            }
            return new Part(output,surface);
        }
        // From buildcrafttransport/models/pipes/stripes.json, one 4×1×1 rod on the selected face.
        private Part nozzle(Direction d){
            var tex=atlas.getSprite(net.minecraft.resources.Identifier.withDefaultNamespace("block/gold_block"));
            var surface=new Material.Baked(tex,false);
            var result=new ArrayList<BakedQuad>(6);
            float x=.5f+.375f*d.getStepX(),y=.5f+.375f*d.getStepY(),z=.5f+.375f*d.getStepZ();
            float rx=d.getStepX()==0?.03125f:.125f,ry=d.getStepY()==0?.03125f:.125f,rz=d.getStepZ()==0?.03125f:.125f;
            var bounds=new AABB(x-rx,y-ry,z-rz,x+rx,y+ry,z+rz);
            for(var side:SIDES){
                var v=points(bounds,side,0);
                var material=BakedQuad.MaterialInfo.of(surface,tex.transparency(),-1,side,0);
                var coords=new long[4];
                for(int i=0;i<4;i++){
                    int k=straight(side)?i:3-i;
                    coords[i]=UVPair.pack(tex.getU(k<2?0:1),tex.getV(k==1||k==2?1:0));
                }
                result.add(new BakedQuad(v[0],v[1],v[2],v[3],coords[0],coords[1],coords[2],coords[3],
                    side,material,BakedNormals.UNSPECIFIED,BakedColors.of(-1)));
            }
            return new Part(result,surface);
        }
        private static int dim(int color){
            return 0xff000000|((int)((color>>16&255)*.725f)<<16)|((int)((color>>8&255)*.725f)<<8)|(int)((color&255)*.725f);
        }
    }
    private static boolean straight(Direction face){return face==Direction.WEST||face==Direction.DOWN||face==Direction.SOUTH;}
    static Vector3f[] points(AABB bound,Direction d,float outward){
        var result=new Vector3f[4];
        for(int i=0;i<4;i++){
            int k=straight(d)?i:3-i;boolean right=k>=2,bottom=k==1||k==2;
            boolean high=d.getAxisDirection()==Direction.AxisDirection.POSITIVE;
            boolean X=d.getAxis()==Direction.Axis.X?high:right;
            boolean Y=d.getAxis()==Direction.Axis.Y?high:!bottom;
            boolean Z=switch(d.getAxis()){case Z->high;case Y->!bottom;case X->right;};
            result[i]=new Vector3f((float)(X?bound.maxX:bound.minX)+d.getStepX()*outward,
                (float)(Y?bound.maxY:bound.minY)+d.getStepY()*outward,(float)(Z?bound.maxZ:bound.minZ)+d.getStepZ()*outward);
        }
        return result;
    }
    static void bake(ModelEvent.ModifyBakingResult event){
        var cache=new Cache(event);
        event.getBakingResult().blockStateModels().replaceAll((s,m)->s.getBlock() instanceof DuctBlock d?new PipeModel(m,s,d,cache):m);
    }
    record Part(List<BakedQuad> quads,Material.Baked particleMaterial,int materialFlags) implements BlockStateModelPart {
        Part(List<BakedQuad> list,Material.Baked mat){this(List.copyOf(list),mat,flags(list));}
        private static int flags(List<BakedQuad> list){
            int result=0;
            for(var q:list)result|=q.materialInfo().flags();
            return result;
        }
        @Override public List<BakedQuad> getQuads(Direction face){return face==null?quads:List.of();}
        @Override public boolean useAmbientOcclusion(){return true;}
    }
    private PipeModel(BlockStateModel raw,BlockState state,DuctBlock block,Cache cache){
        super(raw);this.cache=cache;spec=Duct.spec(block.machineId());
        int linked=0;for(var d:SIDES)if(state.getValue(DuctBlock.arm(d)))linked|=1<<d.ordinal();
        connected=linked;
        base=spec.flow()==Duct.Flow.STRUCTURE?"structure":spec.material()+"_"+spec.flow().name().toLowerCase(Locale.ROOT);
        wood=Set.of("wood","emzuli","diamond_wood").contains(spec.material());
        sort=spec.material().equals("diamond")&&(spec.flow()==Duct.Flow.ITEM||spec.flow()==Duct.Flow.FLUID);
        limit=(spec.material().equals("iron")||spec.material().equals("diamond"))&&(spec.flow()==Duct.Flow.POWER||spec.flow()==Duct.Flow.RF);
    }
    private String sprite(Duct.Appearance view,Direction end,boolean source){
        if(sort)return end==null?base:base+"_"+end.getName()+(end==Direction.WEST&&ClientOptions.blind.get()?"_cb":"");
        if(limit)return base+"_m"+(view.shift()==6?0:128>>view.shift());
        if(wood)return base+(end!=null&&(view.selected()==end||source)?"_filled":"_clear");
        if(spec.material().equals("iron"))return base+(end==null||end==view.selected()?"_clear":"_filled");
        if(spec.material().equals("daizuli")&&end!=null&&end!=view.selected())return base+"_filled";
        if(spec.material().equals("lapis")||spec.material().equals("daizuli"))
            return base+"_"+(view.paint()==8?"silver":DyeColor.byId(view.paint()).getName());
        return base;
    }
    void preview(Duct pipe,Map<BlockPos,net.minecraft.world.level.block.entity.BlockEntity> tiles,List<BlockStateModelPart> parts){
        int inputs=0;
        if(wood&&spec.input())for(var side:SIDES)
            if(!(tiles.get(pipe.getBlockPos().relative(side)) instanceof Duct))inputs|=1<<side.ordinal();
        draw(null,null,Objects.requireNonNullElse(pipe.getModelData().get(Duct.VIEW),Duct.Appearance.DEFAULT),parts,inputs);
    }
    private void draw(BlockAndTintGetter level,BlockPos pos,Duct.Appearance view,List<BlockStateModelPart> parts){draw(level,pos,view,parts,0);}
    private void draw(BlockAndTintGetter level,BlockPos pos,Duct.Appearance view,List<BlockStateModelPart> parts,int inputs){
        for(var d:SIDES){
            boolean arm=(connected&1<<d.ordinal())!=0;
            boolean input=arm&&level!=null&&wood&&spec.input()&&
                !(level.getBlockState(pos.relative(d)).getBlock() instanceof DuctBlock)&&
                (!level.getBlockState(pos.relative(d)).hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)
                ||level.getBlockState(pos.relative(d)).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)==d.getOpposite());
            String texture=sprite(view,arm?d:null,input||(inputs&1<<d.ordinal())!=0);
            parts.add(cache.piece(new Piece(texture,d,arm,-1,false)));
            if(view.dye()>=0){
                String coating=switch(spec.flow()){
                    case STRUCTURE->"colour_border_outer";
                    case FLUID->ClientOptions.border.get()?"colour_border_inner":"overlay_stained";
                    default->"overlay_stained";
                };
                parts.add(cache.piece(new Piece(coating,d,arm,view.dye(),!coating.equals("overlay_stained"))));
            }
        }
        if(spec.material().equals("stripes")&&view.selected()!=null)
            parts.add(cache.nozzles.computeIfAbsent(view.selected(),cache::nozzle));
    }
    @Override public void collectParts(BlockAndTintGetter level,BlockPos pos,BlockState state,RandomSource random,List<BlockStateModelPart> parts){
        draw(level,pos,Objects.requireNonNullElse(level.getModelData(pos).get(Duct.VIEW),Duct.Appearance.DEFAULT),parts);
    }
    @Override public void collectParts(RandomSource random,List<BlockStateModelPart> parts){draw(null,null,Duct.Appearance.DEFAULT,parts);}
    @Override public int materialFlags(BlockAndTintGetter level,BlockPos pos,BlockState state){
        int flags=super.materialFlags(level,pos,state);
        var view=level.getModelData(pos).get(Duct.VIEW);
        if(view!=null){
            if(view.dye()>=0)flags|=BakedQuad.FLAG_TRANSLUCENT;
        }
        return flags;
    }
}
