package industry.ic2.client;

import java.util.*;
import com.mojang.serialization.MapCodec;
import industry.ic2.Obscuration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.*;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.client.resources.model.geometry.*;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.model.quad.BakedColors;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/** The display is made from the three rectangles of the original 32x32 mask. */
final class SampleDisplay implements ItemModel {
    static void register(IEventBus bus){
        var types=DeferredRegister.create(ClientRegistries.ITEM_MODEL_TYPE,"ic2");
        types.register("obscurator",()->Definition.CODEC);types.register(bus);
    }
    private static final class Definition implements ItemModel.Unbaked {
        private static final Identifier BASE=Identifier.parse("ic2:item/tool/electric/obscurator_raw");
        static final MapCodec<Definition> CODEC=MapCodec.unit(new Definition());
        private final CuboidItemModelWrapper.Unbaked base=new CuboidItemModelWrapper.Unbaked(BASE,Optional.empty(),List.of());
        @Override public MapCodec<Definition> type(){return CODEC;}
        @Override public void resolveDependencies(ResolvableModel.Resolver resolver){base.resolveDependencies(resolver);}
        @Override public ItemModel bake(BakingContext ctx,Matrix4fc transform){
            return new SampleDisplay(base.bake(ctx,transform),ctx.blockModelBaker().getModel(BASE).getTopTransforms(),transform);
        }
    }
    private final ItemModel base;
    private final ItemTransforms transforms;
    private final Matrix4fc transform;
    private final Map<Obscuration.Sample,ItemQuads> cache=new LinkedHashMap<>();
    private SampleDisplay(ItemModel base,ItemTransforms transforms,Matrix4fc transform){
        this.base=base;this.transforms=transforms;this.transform=transform;
    }
    private static long uv(BakedQuad q,float x,float y){
        float u=(x-4)/16,v=(y-4)/16;
        float u0=UVPair.unpackU(q.packedUV0()),v0=UVPair.unpackV(q.packedUV0());
        return UVPair.pack(u0+u*(UVPair.unpackU(q.packedUV3())-u0)+v*(UVPair.unpackU(q.packedUV1())-u0),
            v0+u*(UVPair.unpackV(q.packedUV3())-v0)+v*(UVPair.unpackV(q.packedUV1())-v0));
    }
    private static void stripe(List<BakedQuad> list,BakedQuad q,int tint,int depth,int x,int y,int X,int Y){
        var m=q.materialInfo();
        for(int flip=0;flip<2;flip++){
            var side=flip==0?Direction.SOUTH:Direction.NORTH;
            float z=.5f+(flip==0?1:-1)*(.5f+.001f+depth*.001f)/16;
            int a=flip==0?x:X,b=flip==0?X:x;
            var material=new BakedQuad.MaterialInfo(m.sprite(),m.layer(),m.itemRenderType(),m.itemGlintRenderType(),
                m.itemGlintSpecialRenderType(),-1,null,0,false);
            var quad=new BakedQuad(new Vector3f(a/32f,1-y/32f,z),new Vector3f(a/32f,1-Y/32f,z),
                new Vector3f(b/32f,1-Y/32f,z),new Vector3f(b/32f,1-y/32f,z),
                uv(q,a,y),uv(q,a,Y),uv(q,b,Y),uv(q,b,y),side,material);
            list.add(new BakedQuad(quad.position0(),quad.position1(),quad.position2(),quad.position3(),
                quad.packedUV0(),quad.packedUV1(),quad.packedUV2(),quad.packedUV3(),side,material,quad.bakedNormals(),BakedColors.of(tint)));
        }
    }
    private ItemQuads make(Obscuration.Sample sample){
        var model=Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(sample.state());
        var result=new ArrayList<BakedQuad>();int i=0;
        for(var q:PrintedModel.quads(model,sample.face())){
            int tint=i<sample.tints().size()?sample.tints().get(i):-1;
            stripe(result,q,tint,i,5,4,19,5);stripe(result,q,tint,i,4,5,20,19);stripe(result,q,tint,i,5,19,19,20);i++;
        }
        return ItemQuads.split(result);
    }
    @Override public void update(ItemStackRenderState state,ItemStack stack,ItemModelResolver resolver,ItemDisplayContext display,ClientLevel level,ItemOwner owner,int seed){
        base.update(state,stack,resolver,display,level,owner,seed);
        var sample=Obscuration.sample(stack);if(sample==null)return;
        if(cache.size()>256)cache.clear();
        var quads=cache.computeIfAbsent(sample,this::make);if(quads.isEmpty())return;
        state.appendModelIdentityElement(sample);
        var layer=state.newLayer();layer.setQuads(quads);
        layer.setExtents(()->CuboidItemModelWrapper.computeExtents(quads.all()));
        new ModelRenderProperties(false,new Material.Baked(quads.all().getFirst().materialInfo().sprite(),false),transforms).applyToLayer(layer,display);
        layer.setLocalTransform(transform);
    }
}
