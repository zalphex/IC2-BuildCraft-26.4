package industry.ic2;


import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;

public final class Scaffold extends Block {
    static final VoxelShape OUTLINE=Block.box(.5,0,.5,15.5,16,15.5);
    final boolean iron,reinforced;
    final int span;
    Scaffold(String name,Properties p){
        super(p.strength(switch(name){case "wood_scaffold"->.5F;case "reinforced_wood_scaffold"->.6F;case "iron_scaffold"->.8F;default->1F;},
            switch(name){case "wood_scaffold"->.12F;case "reinforced_wood_scaffold"->.24F;case "iron_scaffold"->6F;default->8F;})
            .noOcclusion().randomTicks().sound(name.contains("iron")?BlockSoundSets.METAL:BlockSoundSets.WOOD));
        iron=name.contains("iron");reinforced=name.startsWith("reinforced_");
        span=iron?(reinforced?12:5):(reinforced?5:2);
    }
    @Override public boolean isLadder(BlockState state,LevelReader level,BlockPos pos,LivingEntity entity){return true;}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos pos,CollisionContext ctx){return OUTLINE;}
    @Override public int getBurnOdds(BlockState s,BlockGetter level,BlockPos pos,Direction face){return iron?0:20;}
    @Override public int getIgniteOdds(BlockState s,BlockGetter level,BlockPos pos,Direction face){return iron?0:8;}
    @Override protected void entityInside(BlockState s,Level level,BlockPos pos,Entity e,InsideBlockEffectApplier effects,boolean contact){
        if(!(e instanceof LivingEntity))return;
        e.resetFallDistance();var v=e.getDeltaMovement();
        double y=e instanceof Player&&e.isShiftKeyDown()?(e.isInWater()?.02:.08):e.horizontalCollision?.2:Math.max(v.y,-.07);
        e.setDeltaMovement(Math.clamp(v.x,-.15,.15),y,Math.clamp(v.z,-.15,.15));
    }
    private boolean pillar(BlockGetter w,BlockPos pos){
        while(w.getBlockState(pos).getBlock() instanceof Scaffold)pos=pos.below();
        return w.getBlockState(pos).isRedstoneConductor(w,pos);
    }
    @Override protected InteractionResult useItemOn(ItemStack s,BlockState state,Level w,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit){
        if(reinforced||player.isSecondaryUseActive())return InteractionResult.TRY_WITH_EMPTY_HAND;
        if((iron?s.is(Stacks.ic("iron_fence")):s.getCount()>=2&&(s.is(Items.STICK)||Stacks.matches(s,"#c:rods/wooden")))&&pillar(w,pos)){
            if(!w.isClientSide()&&w.setBlockAndUpdate(pos,Terrain.block(iron?"reinforced_iron_scaffold":"reinforced_wood_scaffold")))
                s.consume(iron?1:2,player);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }
    @Override protected void attack(BlockState state,Level w,BlockPos pos,Player player){
        var s=player.getMainHandItem();
        if(!(w instanceof ServerLevel server)||!(s.getItem() instanceof BlockItem item)||!(item.getBlock() instanceof Scaffold))return;
        while(w.getBlockState(pos).getBlock() instanceof Scaffold)pos=pos.above();
        if(w.isOutsideBuildHeight(pos)||!player.mayUseItemAt(pos,Direction.UP,s)||!player.mayInteract(server,pos))return;
        var hit=new BlockHitResult(Vec3.atBottomCenterOf(pos),Direction.UP,pos.below(),false);
        item.useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,hit));
    }

    private static final class Node {
        final BlockPos pos;
        final Scaffold block;
        int strength=-1;
        Node(BlockPos p,Scaffold b){pos=p;block=b;}
    }
    private static Map<BlockPos,Node> calculate(LevelReader w,BlockPos start,Scaffold block){
        var nodes=new HashMap<BlockPos,Node>();
        var queue=new ArrayDeque<Node>();
        var bases=new ArrayList<Node>();
        var first=new Node(start.immutable(),block);queue.add(first);nodes.put(first.pos,first);
        while(!queue.isEmpty()){
            Node node=queue.remove();
            for(var side:Direction.values()){
                BlockPos at=node.pos.relative(side);
                if(nodes.containsKey(at)||!w.hasChunkAt(at))continue;
                var state=w.getBlockState(at);
                if(state.getBlock() instanceof Scaffold connected){
                    var next=new Node(at,connected);nodes.put(at,next);queue.add(next);
                }else if(side==Direction.DOWN&&state.isRedstoneConductor(w,at))bases.add(node);
            }
        }
        // A ground-supported column restores its own span at every level.
        for(Node base:bases){
            int remaining=0;
            for(var node=base;node!=null;node=nodes.get(node.pos.above())){
                node.strength=Math.max(remaining,node.block.span);
                remaining=node.strength-1;
                queue.add(node);
            }
        }
        // A cantilever transmits only what remains, horizontally and upward.
        while(!queue.isEmpty()){
            var node=queue.remove();
            if(node.strength<=0)continue;
            for(var side:Direction.values()){
                if(side==Direction.DOWN)continue;
                var next=nodes.get(node.pos.relative(side));
                if(next!=null&&next.strength<node.strength-1){
                    next.strength=node.strength-1;queue.add(next);
                }
            }
        }
        return nodes;
    }
    @Override protected boolean canSurvive(BlockState s,LevelReader w,BlockPos p){
        return calculate(w,p,this).get(p).strength>=0;
    }
    @Override protected void neighborChanged(BlockState s,Level w,BlockPos pos,Block b,Orientation o,boolean moved){
        if(!w.isClientSide())w.scheduleTick(pos,this,1);
    }
    @Override protected void randomTick(BlockState s,ServerLevel world,BlockPos pos,RandomSource random){
        if(random.nextInt(8)==0)world.scheduleTick(pos,this,1);
    }
    private static final Map<ServerLevel,Visited> processed=new WeakHashMap<>();
    private static final class Visited {
        long time;
        final it.unimi.dsi.fastutil.longs.LongOpenHashSet seen=new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
    }
    @Override protected void tick(BlockState s,ServerLevel world,BlockPos pos,RandomSource random){
        var v=processed.computeIfAbsent(world,k->new Visited());
        if(v.time!=world.getGameTime()){v.time=world.getGameTime();v.seen.clear();}
        if(v.seen.contains(pos.asLong()))return;
        var nodes=calculate(world,pos,this);
        var removed=new ArrayList<Node>();
        for(var node:nodes.values()){
            v.seen.add(node.pos.asLong());
            if(node.strength<0){
                world.setBlock(node.pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
                Block.dropResources(node.block.defaultBlockState(),world,node.pos);
                removed.add(node);
            }
        }
        for(var node:removed)world.updateNeighborsAt(node.pos,node.block);
    }
}
