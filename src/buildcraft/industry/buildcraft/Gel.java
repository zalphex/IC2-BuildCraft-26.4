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

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.storage.loot.LootParams;

/** Four spreading stages and two drying stages. Only water source blocks can be consumed. */
public final class Gel extends Block implements StateHardness {
    public enum Stage implements net.minecraft.util.StringRepresentable {
        SPREAD_0,SPREAD_1,SPREAD_2,SPREAD_3,GELLING_0,GELLING_1,GEL;
        @Override public String getSerializedName(){return name().toLowerCase(Locale.ROOT);}
    }
    public static final EnumProperty<Stage> STAGE=EnumProperty.create("stage",Stage.class);
    Gel(Properties p){
        super(p.strength(3,6).sound(BlockSoundSets.SLIME_BLOCK).noLootTable());
        registerDefaultState(stateDefinition.any().setValue(STAGE,Stage.SPREAD_0));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(STAGE);}
    @Override public float hardness(BlockState s){
        return switch(s.getValue(STAGE)){
            case GELLING_0,GELLING_1->.6F;
            case GEL->.1F;
            default->3F;
        };
    }
    @Override protected List<ItemStack> getDrops(BlockState state,LootParams.Builder loot){
        int n=state.getValue(STAGE).ordinal()<4?1+loot.getLevel().getRandom().nextInt(2):1;
        return new ArrayList<>(List.of(new ItemStack(item("gelled_water"),n)));
    }
    private static void enqueue(Deque<BlockPos> queue,Set<BlockPos> seen,BlockPos p,Direction[] sides,RandomSource r){
        for(int i=sides.length-1;i>0;i--){
            int j=r.nextInt(i+1);Direction tmp=sides[j];sides[j]=sides[i];sides[i]=tmp;
        }
        for(var d:sides){var test=p.relative(d);if(seen.add(test))queue.addLast(test);}
    }
    @Override protected void tick(BlockState s,ServerLevel w,BlockPos pos,RandomSource r){
        int i=s.getValue(STAGE).ordinal();
        if(i==6)return;
        var next=s.setValue(STAGE,Stage.values()[i+1]);
        if(i>=4){
            for(var d:Direction.values())if(w.getBlockState(pos.relative(d)).is(Blocks.WATER)){
                w.scheduleTick(pos,this,600+r.nextInt(150));return;
            }
            w.setBlockAndUpdate(pos,next);w.scheduleTick(pos,this,400+r.nextInt(150));return;
        }
        var q=new ArrayDeque<BlockPos>();var seen=new HashSet<BlockPos>();seen.add(pos);
        var sides=Direction.values();
        enqueue(q,seen,pos,sides,r);
        var found=new ArrayList<BlockPos>(3);
        for(int step=0;step<10000&&!q.isEmpty()&&found.size()<3;step++){
            var cur=q.removeFirst();
            if(!w.isLoaded(cur))continue;
            var state=w.getBlockState(cur);
            if(state.is(Blocks.WATER)){
                if(state.getFluidState().isSource())found.add(cur);
            }else if(!state.is(this))continue;
            enqueue(q,seen,cur,sides,r);
        }
        int delay=i<3?200:400;
        if(found.size()==3||r.nextDouble()<.5){
            for(var p:found){
                w.setBlockAndUpdate(p,next);w.scheduleTick(p,this,delay+r.nextInt(150));
            }
            w.setBlockAndUpdate(pos,next);
            next.getSounds(w,pos,null).placeSound().ifPresent(sound->w.playSound(null,pos,sound.value(),SoundSource.BLOCKS,1,new float[]{.4f,.6f,.8f,1f}[i]));
        }
        w.scheduleTick(pos,this,delay+r.nextInt(150));
    }
    static final class Gelifier extends Item {
        Gelifier(Properties p){super(p);}
        @Override public InteractionResult use(Level world,Player user,InteractionHand hand){
            Vec3 from=user.getEyePosition();
            var hit=world.clip(new ClipContext(from,from.add(user.getLookAngle().scale(7)),ClipContext.Block.OUTLINE,ClipContext.Fluid.ANY,user));
            BlockPos pos=hit.getBlockPos();
            if(hit.getType()!=HitResult.Type.BLOCK||!world.getBlockState(pos).is(Blocks.WATER))return InteractionResult.FAIL;
            if(world instanceof ServerLevel server){
                var held=user.getItemInHand(hand);
                if(!user.mayInteract(server,pos)||!user.mayUseItemAt(pos,hit.getDirection(),held))return InteractionResult.FAIL;
                var gel=block("water_gel");
                if(!world.setBlockAndUpdate(pos,gel.defaultBlockState()))return InteractionResult.FAIL;
                world.scheduleTick(pos,gel,200);held.consume(1,user);
                world.playSound(null,user.blockPosition(),SoundEvents.SNOWBALL_THROW,SoundSource.NEUTRAL,.5f,.4f/(world.getRandom().nextFloat()*.4f+.8f));
            }
            return InteractionResult.SUCCESS;
        }
    }
}
