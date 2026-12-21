package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import static industry.ic2.Stacks.*;


import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;

/** Original six terrain programs and their individual per-attempt energy budgets. */
public final class Terraformer extends IndustrialMachine {
    public enum Program {
        BLANK(0,0),CHILLING(2000,50),CULTIVATION(4000,40),DESERTIFICATION(2500,40),
        FLATIFICATION(4000,40),IRRIGATION(3000,60),MUSHROOM(8000,25);
        public final int consumption,range;
        Program(int eu,int r){consumption=eu;range=r;}
        static Program of(ItemStack s){
            if(!Stacks.id(s).startsWith("ic2:"))return null;
            return switch(path(s)){
                case "blank_tfbp"->BLANK;case "chilling_tfbp"->CHILLING;case "cultivation_tfbp"->CULTIVATION;
                case "desertification_tfbp"->DESERTIFICATION;case "flatification_tfbp"->FLATIFICATION;
                case "irrigation_tfbp"->IRRIGATION;case "mushroom_tfbp"->MUSHROOM;default->null;
            };
        }
    }
    private int failures,idle;
    private BlockPos last;
    Terraformer(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);dischargeSlot=false;
    }
    @Override public Machine endpoint(){return null;}
    @Override public int[] getSlotsForFace(Direction side){return NOTHING;}
    @Override public boolean canPlaceItem(int slot,ItemStack s){return slot==INPUT&&Program.of(s)!=null;}
    boolean interact(Player p,InteractionHand hand){
        if(p.isSecondaryUseActive())return false;
        if(!level.isClientSide()){
            if(!getItem(INPUT).isEmpty())Block.popResource(level,worldPosition,removeItem(INPUT,1));
            else{
                var s=p.getItemInHand(hand);
                if(Program.of(s)!=null){setItem(INPUT,s.copyWithCount(1));s.consume(1,p);}
            }
        }
        return true;
    }
    @Override public boolean activate(Player player){return interact(player,InteractionHand.MAIN_HAND);}
    @Override boolean perform(ServerLevel server){
        Program bp=Program.of(getItem(INPUT));
        if(bp==null||bp==Program.BLANK||energy<bp.consumption)return running()&&idle++<=30;
        idle=0;
        var rng=server.getRandom();
        int range=last!=null?bp.range/10:bp.range*(Math.min(4,failures)+1)/5;
        BlockPos position=(last!=null?last:worldPosition).offset(
            -rng.nextInt(range+1)+rng.nextInt(range+1),0,-rng.nextInt(range+1)+rng.nextInt(range+1));
        if(apply(server,position,bp)){
            last=position;failures=0;energy-=bp.consumption;
        }else{
            last=null;failures=Math.min(failures+1,4);energy-=bp.consumption/10;
        }
        return true;
    }
    public static boolean apply(ServerLevel world,BlockPos position,Program program){
        if(!world.hasChunkAt(position)||!world.getWorldBorder().isWithinBounds(position))return false;
        if(program==Program.IRRIGATION&&world.getRandom().nextInt(48000)==0){
            world.getWeatherData().setRaining(true);
            return true;
        }
        BlockPos pos=find(world,position,program==Program.MUSHROOM||program==Program.FLATIFICATION?20:10,
            program==Program.MUSHROOM||program==Program.CULTIVATION);
        if(pos==null)return false;
        return switch(program){
            case BLANK->false;
            case CHILLING->cold(world,pos);
            case DESERTIFICATION->desert(world,pos);
            case IRRIGATION->irrigate(world,pos);
            case FLATIFICATION->flatten(world,pos,position.getY());
            case CULTIVATION->cultivate(world,pos);
            case MUSHROOM->grow(world,pos,true);
        };
    }
    private static BlockPos find(ServerLevel w,BlockPos center,int dy,boolean solid){
        if(!w.hasChunkAt(center))return null;
        var scan=new BlockPos.MutableBlockPos(center.getX(),Math.min(w.getMaxY(),center.getY()+dy),center.getZ());
        for(;scan.getY()>=w.getMinY();scan.move(Direction.DOWN)){
            var s=w.getBlockState(scan);
            if(!s.isAir()&&(!solid||s.isRedstoneConductor(w,scan)))return scan.immutable();
        }
        return null;
    }
    private static boolean replace(ServerLevel w,BlockPos pos,Block from,Block to,boolean bottom){
        var p=pos.mutable();
        while(p.getY()>=w.getMinY()&&(w.getBlockState(p).is(from)==bottom))p.move(Direction.DOWN);
        if(bottom?p.getY()==pos.getY():p.getY()<w.getMinY())return false;
        return w.setBlockAndUpdate(bottom?p.above():p.immutable(),to.defaultBlockState());
    }
    private static boolean flatten(ServerLevel w,BlockPos p,int target){
        if(w.getBlockState(p).is(Blocks.SNOW))p=p.below();
        if(p.getY()<target)return w.setBlockAndUpdate(p.above(),Blocks.DIRT.defaultBlockState());
        if(p.getY()==target)return false;
        var s=w.getBlockState(p);
        if(s.is(Blocks.SNOW_BLOCK)||s.is(Blocks.ICE)||s.is(Blocks.GRASS_BLOCK)||s.is(Blocks.STONE)
            ||s.is(Blocks.GRAVEL)||s.is(BlockTags.SAND)||s.is(Blocks.DIRT)||s.is(BlockTags.LEAVES)
            ||s.is(BlockTags.LOGS)||plant(s)&&!(s.getBlock() instanceof DoublePlantBlock))
            return w.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());
        return false;
    }
    private static boolean snow(ServerLevel w,BlockPos p){
        var found=find(w,p,16,false);
        if(found==null||p.getY()>found.getY())return false;
        var s=w.getBlockState(found);
        if(s.is(Blocks.SNOW)||s.is(Blocks.SNOW_BLOCK))return true;
        placeSnow(w,found,s);
        return false;
    }
    private static boolean placeSnow(ServerLevel w,BlockPos p,BlockState below){
        var flake=Blocks.SNOW.defaultBlockState();
        return (flake.canSurvive(w,p.above())||below.is(Blocks.ICE))&&w.setBlockAndUpdate(p.above(),flake);
    }
    private static boolean cold(ServerLevel w,BlockPos p){
        var s=w.getBlockState(p);
        if(s.is(Blocks.WATER))return w.setBlockAndUpdate(p,Blocks.ICE.defaultBlockState());
        if(s.is(Blocks.ICE)&&w.getBlockState(p.below()).is(Blocks.WATER))
            return w.setBlockAndUpdate(p.below(),Blocks.ICE.defaultBlockState());
        if(s.is(Blocks.SNOW)){
            boolean enclosed=true;
            for(var side:Direction.Plane.HORIZONTAL)if(!snow(w,p.relative(side))){enclosed=false;break;}
            if(enclosed)return w.setBlockAndUpdate(p,Blocks.SNOW_BLOCK.defaultBlockState());
            int layers=s.getValue(SnowLayerBlock.LAYERS);
            if(layers<8)return w.setBlockAndUpdate(p,s.setValue(SnowLayerBlock.LAYERS,layers+1));
        }
        return placeSnow(w,p,s);
    }
    private static final Block[] GARDEN={Blocks.SHORT_GRASS,Blocks.SHORT_GRASS,Blocks.FERN,Blocks.POPPY,Blocks.DANDELION,
        Blocks.TALL_GRASS,Blocks.ROSE_BUSH,Blocks.SUNFLOWER,Blocks.OAK_SAPLING,Blocks.SPRUCE_SAPLING,Blocks.BIRCH_SAPLING,
        Blocks.JUNGLE_SAPLING,Blocks.ACACIA_SAPLING,Blocks.DARK_OAK_SAPLING,Blocks.WHEAT,Blocks.RED_MUSHROOM,
        Blocks.BROWN_MUSHROOM,Blocks.PUMPKIN,Blocks.MELON};
    private static boolean plant(BlockState s){
        for(Block b:GARDEN)if(s.is(b))return true;
        return s.is(((BlockItem)ic("rubber_sapling")).getBlock());
    }
    private static boolean cultivate(ServerLevel w,BlockPos p){
        if(replace(w,p,Blocks.SAND,Blocks.DIRT,true))return true;
        for(int i=0;i<4&&replace(w,p,Blocks.END_STONE,Blocks.DIRT,true);i++){}
        var ground=w.getBlockState(p);
        if(ground.is(Blocks.DIRT))return w.setBlockAndUpdate(p,Blocks.GRASS_BLOCK.defaultBlockState());
        if(!ground.is(Blocks.GRASS_BLOCK))return false;
        var top=p.above();var s=w.getBlockState(top);
        if(!s.isAir()&&!(s.is(Blocks.SHORT_GRASS)&&w.getRandom().nextInt(4)==0))return false;
        int idx=w.getRandom().nextInt(GARDEN.length+1);
        Block seed=idx<GARDEN.length?GARDEN[idx]:((BlockItem)ic("rubber_sapling")).getBlock();
        if(seed instanceof CropBlock)w.setBlockAndUpdate(p,Blocks.FARMLAND.defaultBlockState());
        if(seed instanceof DoublePlantBlock){
            if(!w.isEmptyBlock(top.above()))return false;
            DoublePlantBlock.placeAt(w,seed.defaultBlockState(),top,Block.UPDATE_ALL);
            return true;
        }
        return w.setBlockAndUpdate(top,seed.defaultBlockState());
    }
    private static boolean desert(ServerLevel w,BlockPos p){
        if(replace(w,p,Blocks.DIRT,Blocks.SAND,false)||replace(w,p,Blocks.GRASS_BLOCK,Blocks.SAND,false)||
            replace(w,p,Blocks.FARMLAND,Blocks.SAND,false)){
            replace(w,p,Blocks.DIRT,Blocks.SAND,false);return true;
        }
        var s=w.getBlockState(p);
        if(s.is(Blocks.WATER)||s.is(Blocks.SNOW)||s.is(BlockTags.LEAVES)||plant(s)){
            w.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());
            if(plant(w.getBlockState(p.above())))w.setBlockAndUpdate(p.above(),Blocks.AIR.defaultBlockState());
            return true;
        }
        if(s.is(Blocks.ICE)||s.is(Blocks.SNOW_BLOCK))return w.setBlockAndUpdate(p,Blocks.WATER.defaultBlockState());
        return (s.is(BlockTags.LOGS)||s.is(BlockTags.PLANKS))&&w.getRandom().nextInt(15)==0&&w.setBlockAndUpdate(p,Blocks.FIRE.defaultBlockState());
    }
    private static boolean irrigate(ServerLevel w,BlockPos p){
        if(replace(w,p,Blocks.SAND,Blocks.DIRT,true)){replace(w,p,Blocks.SAND,Blocks.DIRT,true);return true;}
        var s=w.getBlockState(p);
        if(s.getBlock() instanceof BonemealableBlock b&&b.isValidBonemealTarget(w,p,s,BonemealSource.INTERACTION)){
            b.performBonemeal(w,w.getRandom(),p,s,BonemealSource.INTERACTION);return true;
        }
        if(s.is(BlockTags.LOGS)){
            var up=p.above();
            if(!w.isEmptyBlock(up))return false;
            w.setBlockAndUpdate(up,s);
            for(var d:Direction.Plane.HORIZONTAL){
                var leaf=w.getBlockState(p.relative(d));
                if(leaf.is(BlockTags.LEAVES)){
                    for(var side:Direction.values())if(w.isEmptyBlock(up.relative(side)))w.setBlockAndUpdate(up.relative(side),leaf);
                    break;
                }
            }
            return true;
        }
        if(s.is(Blocks.FIRE))return w.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());
        if(s.is(Blocks.SHORT_GRASS))for(var side:Direction.Plane.HORIZONTAL){
            if(w.getRandom().nextBoolean())continue;
            var dst=find(w,p.relative(side),0,false);
            if(dst==null)continue;
            var other=w.getBlockState(dst);
            if(other.is(Blocks.DIRT))return w.setBlockAndUpdate(dst,Blocks.GRASS_BLOCK.defaultBlockState());
            if(other.is(Blocks.GRASS_BLOCK))return w.setBlockAndUpdate(dst.above(),Blocks.SHORT_GRASS.defaultBlockState());
        }
        return false;
    }
    private static void biome(ServerLevel w,BlockPos p){
        var chunk=w.getChunkAt(p);
        var target=w.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.MUSHROOM_FIELDS);
        chunk.fillBiomes(new BiomeResolver(){
            public Holder<Biome> getBiome(int x,int y,int z){return x==p.getX()&&z==p.getZ()?target:chunk.getBiome(x,y,z);}
            @Override public PalettedContainer<Holder<Biome>> fillSection(PalettedContainerRO<Holder<Biome>> base,int x,int y,int z){
                var copy=base.copy();
                for(int i=0;i<16;i++)copy.set(p.getX()&15,i,p.getZ()&15,target);
                return copy;
            }
        });
        chunk.markUnsaved();w.getChunkSource().chunkMap.resendBiomesForChunks(List.of(chunk));
    }
    private static boolean giant(BlockState s){return s.is(Blocks.BROWN_MUSHROOM_BLOCK)||s.is(Blocks.RED_MUSHROOM_BLOCK);}
    private static boolean small(BlockState s){return s.is(Blocks.BROWN_MUSHROOM)||s.is(Blocks.RED_MUSHROOM);}
    private static boolean grow(ServerLevel w,BlockPos p,boolean large){
        for(int x=-1;x<=0;x++)for(int z=-1;z<=0;z++)for(int y=5;y>=-1;y--){
            var at=p.offset(x,y,z);if(!w.hasChunkAt(at))continue;
            var s=w.getBlockState(at);
            if(s.isAir())continue;
            if(large){
                if(small(s))break;
                if(grow(w,at,false))return true;
            }else{
                if(s.is(Blocks.MYCELIUM)||giant(s))break;
                if(s.is(Blocks.DIRT)||s.is(Blocks.GRASS_BLOCK)){
                    w.setBlockAndUpdate(at,Blocks.MYCELIUM.defaultBlockState());biome(w,at);return true;
                }
            }
        }
        var above=p.above();var state=w.getBlockState(above);
        if(large){
            if(small(state)&&((MushroomBlock)state.getBlock()).growMushroom(w,above,state,w.getRandom())){
                for(int x=-1;x<=0;x++)for(int z=-1;z<=0;z++){
                    var dst=above.offset(x,0,z);if(small(w.getBlockState(dst)))w.setBlockAndUpdate(dst,Blocks.AIR.defaultBlockState());
                }
                return true;
            }
        }else{
            var below=w.getBlockState(p);
            if(giant(below))w.setBlockAndUpdate(p,Blocks.MYCELIUM.defaultBlockState());
            else if(!below.is(Blocks.MYCELIUM))return false;
            if(state.isAir()||state.is(Blocks.SHORT_GRASS))
                return w.setBlockAndUpdate(above,(w.getRandom().nextBoolean()?Blocks.BROWN_MUSHROOM:Blocks.RED_MUSHROOM).defaultBlockState());
        }
        return false;
    }
}
