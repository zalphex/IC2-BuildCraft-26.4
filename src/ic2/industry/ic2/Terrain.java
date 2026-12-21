package industry.ic2;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.tags.*;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.*;
import net.minecraft.world.level.levelgen.placement.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Ic2WorldDecorator, WorldGenRubTree and Experimental general.ini, adapted to the 26.4 feature registry. */
public final class Terrain {
    private Terrain(){}
    static Identifier key(String id){return Identifier.fromNamespaceAndPath("ic2",id);}
    static BlockState block(String id){return BuiltInRegistries.BLOCK.getOptional(key(id)).orElseThrow().defaultBlockState();}
    static TreeGrower grower() {
        var tree=ResourceKey.create(Registries.FEATURE,key("rubber_tree"));
        return new TreeGrower(WeightedList.of(tree),WeightedList.of(),WeightedList.of(),tree);
    }
    static void register(IEventBus bus) {
        var types=DeferredRegister.create(Registries.FEATURE_TYPE,"ic2");
        types.register("rubber_tree",()->Tree.CODEC);
        types.register("rubber_grove",()->Grove.CODEC);
        var modifiers=DeferredRegister.create(Registries.PLACEMENT_MODIFIER_TYPE,"ic2");
        modifiers.register("overworld",()->Overworld.CODEC);
        modifiers.register("deposit",()->OreSettings.Scatter.CODEC);
        modifiers.register(bus);
        types.register(bus);
    }
    public static final class Tree implements Feature {
        static final Tree INSTANCE=new Tree();
        static final MapCodec<Tree> CODEC=MapCodec.unit(INSTANCE);
        private static final Direction[] HOLES={Direction.SOUTH,Direction.WEST,Direction.NORTH,Direction.EAST};
        public MapCodec<Tree> codec(){return CODEC;}
        public boolean place(WorldGenLevel level,ChunkGenerator generator,RandomSource random,BlockPos pos) {
            if(!block("rubber_sapling").canSurvive(level,pos)||!level.isEmptyBlock(pos.above()))return false;
            BlockState trunk=block("rubber_wood"),leaves=block("rubber_leaves");
            int height=1;
            while(height<8 && level.isEmptyBlock(pos.above(height)))height++;
            if(height<2)return false;
            height-=random.nextInt(height/2+1);
            int chance=25;
            for(int y=0;y<height;y++) {
                BlockState state=trunk;
                if(random.nextInt(100)<=chance) {
                    chance-=10;
                    state=trunk.setValue(RubberWood.RESIN,RubberWood.Resin.hole(HOLES[random.nextInt(4)],true));
                }
                setBlock(level,pos.above(y),state);
                if(height<4 || height<7&&y>1 || y>2) {
                    int thin=Math.max(1,y+4-height);
                    for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++) {
                        int x=Math.abs(dx),z=Math.abs(dz);
                        if(x<=1&&z<=1||x<=1&&random.nextInt(thin)==0||z<=1&&random.nextInt(thin)==0) {
                            var p=pos.offset(dx,y,dz);
                            if(level.isEmptyBlock(p))setBlock(level,p,leaves.setValue(LeavesBlock.DISTANCE,Math.max(1,x+z)));
                        }
                    }
                }
            }
            for(int j=0;j<=height/4+random.nextInt(2);j++) {
                BlockPos p=pos.above(height+j);
                if(level.isEmptyBlock(p))setBlock(level,p,leaves.setValue(LeavesBlock.DISTANCE,j+1));
            }
            return true;
        }
    }
    public static final class Grove implements Feature {
        static final MapCodec<Grove> CODEC=MapCodec.unit(new Grove());
        public MapCodec<Grove> codec(){return CODEC;}
        public boolean place(WorldGenLevel level,ChunkGenerator generator,RandomSource random,BlockPos origin) {
            return grow(level,generator,random,origin,OreSettings.trees(level),Heightmap.Types.WORLD_SURFACE_WG);
        }
        static boolean grow(WorldGenLevel level,ChunkGenerator generator,RandomSource random,BlockPos origin,double scale,Heightmap.Types map){
            if(scale<=0)return false;
            int amount=0;
            for(int i=0;i<4;i++) {
                var biome=level.getBiome(origin.getX()+8+(i&1)*15,level.getSeaLevel(),origin.getZ()+8+(i>>1)*15);
                if(biome.is(Biomes.SWAMP)||biome.is(Biomes.MANGROVE_SWAMP))amount+=random.nextInt(10)+5;
                if(biome.is(BiomeTags.IS_FOREST)||biome.is(BiomeTags.IS_JUNGLE))amount+=random.nextInt(5)+1;
            }
            amount=(int)Math.round(amount*scale)/2;
            if(amount<=0||random.nextInt(100)>=amount)return false;
            boolean ok=false;
            for(int i=0;i<amount;i++){
                var site=level.getHeightmapPos(map,origin.offset(8+random.nextInt(16),0,8+random.nextInt(16)));
                if(Tree.INSTANCE.place(level,generator,random,site))ok=true;else amount-=3;
            }
            return ok;
        }
    }
    /** Excludes dimensions which borrow the Overworld biome list. */
    public static final class Overworld implements PlacementFilter {
        static final MapCodec<Overworld> CODEC=MapCodec.unit(new Overworld());
        public MapCodec<Overworld> codec(){return CODEC;}
        public boolean shouldPlace(PlacementContext ctx,RandomSource random,BlockPos origin){
            if(!ctx.level().getLevel().dimension().equals(Level.OVERWORLD))return false;
            if(!OreSettings.iridium.get()&&ctx.topFeature().flatMap(v->v.feature().unwrapKey())
                .map(k->k.identifier().getPath().startsWith("ore_iridium_")).orElse(false))return false;
            return true;
        }
    }
}
