package industry.buildcraft;

import industry.ic2.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import static industry.buildcraft.BuildCraft.*;


import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.alchemy.*;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/**
 * One palette entry. A saved block never supplies its own price or an arbitrary tile id.
 * Read it back through the same rules as a scan before using it, including library imports.
 */
public final class Stamp {
    public static final Stamp AIR=new Stamp(Blocks.AIR.defaultBlockState(),new CompoundTag(),Construction.Bundle.EMPTY);
    private final BlockState state;
    private final CompoundTag data;
    private final Construction.Bundle cost;
    private Stamp(BlockState state,CompoundTag data,Construction.Bundle cost){
        this.state=state;this.data=data;this.cost=cost;
    }
    public BlockState state(){return state;}
    public boolean air(){return this==AIR;}
    public Construction.Bundle cost(){return cost;}
    @Override public int hashCode(){return state.hashCode()*31+data.hashCode();}
    @Override public boolean equals(Object other){return other instanceof Stamp s&&s.state==state&&s.data.equals(data);}
    public CompoundTag write(){
        var v=new CompoundTag();v.store("State",BlockState.CODEC,state);
        if(!data.isEmpty())v.put("Data",data.copy());return v;
    }
    public static Stamp read(CompoundTag v,HolderGetter.Provider access){
        var s=v.read("State",BlockState.CODEC).orElse(Blocks.AIR.defaultBlockState());
        return of(s,v.getCompoundOrEmpty("Data"),access);
    }
    public static Stamp capture(ServerLevel w,BlockPos p){
        var s=w.getBlockState(p);
        if(s.isAir())return AIR;
        var tile=s.hasBlockEntity()?w.getBlockEntity(p):null;
        var tag=tile==null?new CompoundTag():tile.saveCustomOnly(w.registryAccess());
        return of(s,tag,w.registryAccess());
    }
    public Stamp rotate(Rotation r,HolderGetter.Provider access){
        if(r==Rotation.NONE||air())return this;
        if(state.getBlock() instanceof DuctBlock)return of(state,PipePlan.clean(data,r,state,access),access);
        var next=normalize(state.rotate(r));
        return next==state?this:new Stamp(next,data,cost);
    }
    private static <T extends Comparable<T>> BlockState reset(BlockState s,Property<T> p){
        return s.setValue(p,s.getBlock().defaultBlockState().getValue(p));
    }
    // Properties determined by ticking or by the adjacent blocks are not damage to a build.
    private static BlockState normalize(BlockState s){
        Block b=s.getBlock();
        if(b instanceof DuctBlock)return b.defaultBlockState();
        String id=BuiltInRegistries.BLOCK.getKey(b).getPath();
        for(var p:s.getProperties()){
            boolean ignore=switch(p.getName()){
                case "open","powered","triggered","extended","power","moisture","enabled","occupied","age","stage",
                    "bites","honey_level","has_record","has_book","berries","hatch","unstable","attached" -> true;
                case "lit" -> b instanceof AbstractFurnaceBlock||id.contains("redstone")||b instanceof CandleBlock;
                case "hinge" -> b instanceof DoorBlock;
                case "shape" -> b instanceof BaseRailBlock||b instanceof StairBlock;
                case "north","east","south","west","up","down" -> b==Blocks.REDSTONE_WIRE||b instanceof FenceBlock
                    ||b instanceof WallBlock||b instanceof IronBarsBlock||b instanceof TripWireBlock;
                case "distance" -> b instanceof LeavesBlock;
                default -> false;
            };
            if(ignore)s=reset(s,p);
        }
        // Harvested foliage is always placed as persistent.
        if(b instanceof LeavesBlock)s=s.setValue(PERSISTENT,true);
        return s;
    }
    private static BlockEntity scratch(BlockState state,HolderGetter.Provider access,CompoundTag safe){
        if(!(state.getBlock() instanceof EntityBlock block))return null;
        var be=block.newBlockEntity(BlockPos.ZERO,state);
        if(be!=null&&!safe.isEmpty())be.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,access,safe));
        return be;
    }
    /** Detached render source. Only visual fields are relevant, never a container's contents. */
    public BlockEntity preview(Level client,BlockPos pos){
        if(!client.isClientSide()||!(state.getBlock() instanceof EntityBlock block))return null;
        var be=block.newBlockEntity(pos,state);
        if(be instanceof BannerBlockEntity||be instanceof SignBlockEntity||be instanceof Duct){
            if(!data.isEmpty())be.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,client.registryAccess(),data));
        }else if(!(be instanceof ChestBlockEntity||block instanceof BedBlock||be instanceof ShulkerBoxBlockEntity))return null;
        return be;
    }
    private static CompoundTag fields(CompoundTag in,String...keys){
        var out=new CompoundTag();for(var k:keys)if(in.contains(k))out.put(k,in.get(k).copy());return out;
    }
    private static List<Component> text(List<Component> source){
        return source.stream().map(c->(Component)Component.literal(c.getString(384))).toList();
    }
    private static CompoundTag tile(BlockState s,CompoundTag v,HolderGetter.Provider access,List<ItemStack> bill){
        var out=new CompoundTag();
        if(!s.hasBlockEntity())return out;
        var be=scratch(s,access,out);
        if(be instanceof BannerBlockEntity){
            var b=(BannerBlockEntity)scratch(s,access,fields(v,"patterns","Patterns"));
            bill.set(0,b.getItem());return fields(b.saveCustomOnly(access),"patterns","Patterns");
        }
        if(be instanceof SignBlockEntity){
            var sign=(SignBlockEntity)scratch(s,access,fields(v,"front_text","back_text","is_waxed"));
            // Do not transport click events or hidden commands between servers.
            for(var side:SignTextSlot.values()){
                var line=sign.getText(side);
                sign.setText(new SignText(text(line.getMessages(false)),text(line.getMessages(true)),line.getColor(),line.hasGlowingText()),side);
            }
            return fields(sign.saveCustomOnly(access),"front_text","back_text","is_waxed");
        }
        if(be instanceof Container c){
            var contents=NonNullList.withSize(c.getContainerSize(),ItemStack.EMPTY);
            var view=TagValueInput.create(ProblemReporter.DISCARDING,access,fields(v,"Items"));
            ContainerHelper.loadAllItems(view,contents);
            for(var item:contents)if(!item.isEmpty()){
                if(item.getCount()>item.getMaxStackSize())throw new IllegalArgumentException("Invalid schematic slot count");
                bill.add(item.copy());
            }
            var output=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,access);
            ContainerHelper.saveAllItems(output,contents);out=output.buildResult();
        }
        return out;
    }
    private static Stamp of(BlockState s,CompoundTag v,HolderGetter.Provider access){
        if(s.isAir())return AIR;
        var b=s.getBlock();
        if(b instanceof DuctBlock){
            var clean=PipePlan.clean(v,Rotation.NONE,s,access);
            return new Stamp(b.defaultBlockState(),clean,new Construction.Bundle(PipePlan.bill(s,clean,access),"",0));
        }
        if(b instanceof LiquidBlock){
            var f=s.getFluidState();if(f.isEmpty())return AIR;
            String id=BuiltInRegistries.FLUID.getKey(f.getType()).toString();
            return new Stamp(s,new CompoundTag(),new Construction.Bundle(List.of(),id,f.isSource()?1000:0));
        }
        if(!BuiltInRegistries.BLOCK.getKey(b).getNamespace().equals("minecraft")||b instanceof BaseFireBlock
            ||b instanceof PistonHeadBlock||b==Blocks.ENDER_CHEST||s.getDestroySpeed(EmptyBlockGetter.INSTANCE,BlockPos.ZERO)<0)return AIR;
        s=normalize(s);
        int count=1;
        if(s.hasProperty(SLAB_TYPE)&&s.getValue(SLAB_TYPE)==SlabType.DOUBLE)count=2;
        for(var p:List.of(LAYERS,PICKLES,CANDLES))if(s.hasProperty(p))count=s.getValue(p);
        var bill=new ArrayList<ItemStack>();
        String id=BuiltInRegistries.BLOCK.getKey(b).getPath();
        boolean top=secondary(s);
        Item base=switch(id){
            case "farmland","dirt_path"->Items.DIRT;
            case "wheat"->Items.WHEAT_SEEDS;
            case "beetroots"->Items.BEETROOT_SEEDS;
            case "carrots"->Items.CARROT;
            case "potatoes"->Items.POTATO;
            case "pumpkin_stem","attached_pumpkin_stem"->Items.PUMPKIN_SEEDS;
            case "melon_stem","attached_melon_stem"->Items.MELON_SEEDS;
            case "redstone_wire"->Items.REDSTONE;
            case "tripwire"->Items.STRING;
            case "wall_torch"->Items.TORCH;
            case "soul_wall_torch"->Items.SOUL_TORCH;
            case "redstone_wall_torch"->Items.REDSTONE_TORCH;
            case "water_cauldron","powder_snow_cauldron","lava_cauldron"->Items.CAULDRON;
            default->b instanceof FlowerPotBlock?Items.FLOWER_POT:b.asItem();
        };
        if(base==Items.AIR&&!top)return AIR;
        if(!top)bill.add(new ItemStack(base,count));
        if(b instanceof FlowerPotBlock pot&&pot.getPotted()!=Blocks.AIR)bill.add(new ItemStack(pot.getPotted()));
        if(b==Blocks.WATER_CAULDRON)for(int i=0;i<s.getValue(LayeredCauldronBlock.LEVEL);i++)
            bill.add(PotionContents.createItemStack(Items.POTION,Potions.WATER));
        String fluid=s.hasProperty(WATERLOGGED)&&s.getValue(WATERLOGGED)?"minecraft:water":b==Blocks.LAVA_CAULDRON?"minecraft:lava":"";
        if(b==Blocks.POWDER_SNOW_CAULDRON)bill.add(new ItemStack(Items.POWDER_SNOW_BUCKET));
        if(b==Blocks.COMPOSTER)s=s.setValue(ComposterBlock.LEVEL,0);
        if(s.hasProperty(RespawnAnchorBlock.CHARGE))s=s.setValue(RespawnAnchorBlock.CHARGE,0);
        var data=tile(s,v,access,bill);
        return new Stamp(s,data,new Construction.Bundle(Materials.merge(bill),fluid,fluid.isEmpty()?0:1000));
    }
    private static boolean secondary(BlockState s){
        return (s.hasProperty(DOUBLE_BLOCK_HALF)&&s.getValue(DOUBLE_BLOCK_HALF)==DoubleBlockHalf.UPPER)
            ||(s.hasProperty(BED_PART)&&s.getValue(BED_PART)==BedPart.HEAD);
    }
    public boolean correct(ServerLevel world,BlockPos pos){
        var current=world.getBlockState(pos);
        if(state.getBlock() instanceof LiquidBlock&&!state.getFluidState().isSource())return true;
        if(state.getBlock() instanceof DuctBlock)return current.getBlock() instanceof DuctBlock;
        return state.getBlock()==current.getBlock()&&normalize(current)==state;
    }
    public boolean placeable(ServerLevel world,BlockPos pos){
        var old=world.getBlockState(pos);
        return old.isAir()||state.getBlock() instanceof LiquidBlock&&old.getBlock()==state.getBlock()&&!old.getFluidState().isSource();
    }
    private boolean support(ServerLevel world,BlockPos pos){
        if(state.hasProperty(BED_PART)&&state.getValue(BED_PART)==BedPart.HEAD){
            var bottom=world.getBlockState(pos.relative(state.getValue(HORIZONTAL_FACING).getOpposite()));
            return bottom.is(state.getBlock())&&bottom.getValue(BED_PART)==BedPart.FOOT&&bottom.getValue(HORIZONTAL_FACING)==state.getValue(HORIZONTAL_FACING);
        }
        if(state.hasProperty(DOUBLE_BLOCK_HALF)&&state.getValue(DOUBLE_BLOCK_HALF)==DoubleBlockHalf.UPPER){
            var bottom=world.getBlockState(pos.below());
            return bottom.is(state.getBlock())&&bottom.getValue(DOUBLE_BLOCK_HALF)==DoubleBlockHalf.LOWER;
        }
        return state.canSurvive(world,pos);
    }
    public boolean ready(ServerLevel world,BlockPos pos){
        return !air()&&support(world,pos)&&world.isUnobstructed(state,pos,CollisionContext.empty());
    }
    public boolean build(ServerLevel world,BlockPos pos,Player user,boolean replace){
        if(!world.isInWorldBounds(pos)||!world.getWorldBorder().isWithinBounds(pos)||!world.mayInteract(user,pos)
            ||!ready(world,pos)||!(placeable(world,pos)||replace&&world.getBlockState(pos).canBeReplaced()))return false;
        var snapshot=BlockSnapshot.create(world.dimension(),world,pos);
        var next=state;
        if(!state.hasProperty(BED_PART)&&!state.hasProperty(DOUBLE_BLOCK_HALF)&&!(state.getBlock() instanceof LiquidBlock)){
            next=Block.updateFromNeighbourShapes(state,world,pos);if(next.isAir())return false;
        }
        if(!world.setBlock(pos,next,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE))return false;
        if(EventHooks.onBlockPlace(user,snapshot,Direction.UP)){snapshot.restore();return false;}
        if(!data.isEmpty()&&world.getBlockEntity(pos) instanceof BlockEntity be){
            be.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,world.registryAccess(),data.copy()));
            be.setChanged();if(be instanceof Duct pipe)pipe.rebuild();
        }
        world.sendBlockUpdated(pos,next,next,Block.UPDATE_CLIENTS);
        world.updateNeighborsAt(pos,next.getBlock());
        next.updateNeighbourShapes(world,pos,Block.UPDATE_ALL);
        var sounds=next.getSounds(world);
        sounds.placeSound().ifPresent(sound->world.playSound(null,pos,sound.value(),net.minecraft.sounds.SoundSource.BLOCKS,(sounds.volume()+1)/2,sounds.pitch()*.8f));
        return true;
    }
}
