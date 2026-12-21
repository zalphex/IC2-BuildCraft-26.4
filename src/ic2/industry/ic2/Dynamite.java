package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.neoforge.registries.DeferredBlock;

public final class Dynamite extends Item implements ProjectileItem {
    static DeferredBlock<Block> BLOCK;
    private final boolean sticky,remote;
    Dynamite(String key,Properties p){
        super(key.equals("remote")?p.stacksTo(1):p.stacksTo(16).dispensed(ResourceKey.create(Registries.DISPENSE_BEHAVIOR,Identifier.parse("minecraft:default_projectile"))));
        sticky=key.equals("dynamite_sticky");remote=key.equals("remote");
    }
    static List<BlockPos> targets(ItemStack item){
        return new ArrayList<>(Stacks.data(item).read("ic2_targets",BlockPos.CODEC.listOf()).orElse(List.of()));
    }
    static void store(ItemStack stack,List<BlockPos> positions){Stacks.update(stack,t->t.store("ic2_targets",BlockPos.CODEC.listOf(),positions));}
    static void pair(ServerLevel world,BlockPos pos,ItemStack remote){
        var state=world.getBlockState(pos);
        if(!state.is(BLOCK.get()))return;
        var positions=targets(remote);
        boolean linked=state.getValue(Stick.LINKED);
        if(linked&&!positions.remove(pos))return;
        if(!linked&&!positions.contains(pos))positions.add(pos);
        world.setBlockAndUpdate(pos,state.setValue(Stick.LINKED,!linked));store(remote,positions);
    }
    public static void launch(ServerLevel world,ItemStack remote,LivingEntity owner){
        var list=targets(remote);
        list.removeIf(pos->{
            if(!world.isLoaded(pos))return false;
            if(world.getBlockState(pos).getValueOrElse(Stick.LINKED,false)&&world.getBlockState(pos).is(BLOCK.get()))Stick.light(world,pos,owner,false);
            return true;
        });
        store(remote,list);
        if(owner!=null)FactorySounds.play(world,owner.blockPosition(),"dynamiteomote");
    }
    @Override public InteractionResult useOn(UseOnContext ctx){
        if(sticky)return InteractionResult.PASS;
        var world=ctx.getLevel();var p=ctx.getClickedPos();var face=ctx.getClickedFace();
        if(remote){
            if(world instanceof ServerLevel server)pair(server,p,ctx.getItemInHand());
            return InteractionResult.SUCCESS;
        }
        var target=p.relative(face);
        if(!world.isEmptyBlock(target))return InteractionResult.FAIL;
        if(face==Direction.DOWN||!Stick.supported(world,target,face)){
            face=null;
            for(var side:Mining.SIDES)if(side!=Direction.DOWN&&Stick.supported(world,target,side)){face=side;break;}
            if(face==null)return InteractionResult.FAIL;
        }
        if(world instanceof ServerLevel&&world.setBlockAndUpdate(target,BLOCK.get().defaultBlockState().setValue(Stick.SIDE,face)))
            ctx.getItemInHand().consume(1,ctx.getPlayer());
        return InteractionResult.SUCCESS;
    }
    @Override public Projectile asProjectile(Level level,Position pos,ItemStack item,Direction direction){
        var entity=new Flying((sticky?Explosives.STICKY:Explosives.THROWN).get(),level);
        entity.setPos(pos.x(),pos.y(),pos.z());entity.setItem(item.copyWithCount(1));
        return entity;
    }
    @Override public InteractionResult use(Level world,Player user,InteractionHand hand){
        if(world instanceof ServerLevel server){
            var s=user.getItemInHand(hand);
            if(remote)launch(server,s,user);
            else{
                var projectile=new Flying((sticky?Explosives.STICKY:Explosives.THROWN).get(),world);
                var angle=Math.toRadians(user.getYRot());
                projectile.setOwner(user);projectile.setItem(s.copyWithCount(1));
                projectile.setPos(user.getEyePosition().add(-Math.cos(angle)*.16,-.1,-Math.sin(angle)*.16));
                var dir=user.getLookAngle();
                projectile.shoot(dir.x,dir.y,dir.z,1,1);
                if(server.addFreshEntity(projectile))s.consume(1,user);
                world.playSound(null,user.blockPosition(),SoundEvents.ARROW_SHOOT,SoundSource.PLAYERS,.5F,.4F/(world.getRandom().nextFloat()*.4F+.8F));
            }
        }
        return InteractionResult.SUCCESS;
    }
    public static final class Stick extends Block {
        public static final BooleanProperty LINKED=BooleanProperty.create("linked");
        static final EnumProperty<Direction> SIDE=EnumProperty.create("facing",Direction.class,d->d!=Direction.DOWN);
        Stick(Properties p){super(p);registerDefaultState(stateDefinition.any().setValue(SIDE,Direction.UP).setValue(LINKED,false));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(SIDE,LINKED);}
        @Override protected VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext ctx){
            return switch(state.getValue(SIDE)){
                case NORTH->Block.box(6,3,10,10,14,16);case SOUTH->Block.box(6,3,0,10,14,6);
                case WEST->Block.box(10,3,6,16,14,10);case EAST->Block.box(0,3,6,6,14,10);
                default->Block.box(6,0,6,10,11,10);
            };
        }
        static boolean supported(Level world,BlockPos pos,Direction face){
            var anchor=pos.relative(face.getOpposite());
            return world.getBlockState(anchor).isFaceSturdy(world,anchor,face);
        }
        public static void light(ServerLevel world,BlockPos pos,LivingEntity owner,boolean chain){
            if(!world.getBlockState(pos).is(BLOCK.get()))return;
            var stick=new Flying(Explosives.STICKY.get(),world);
            stick.setPos(Vec3.atCenterOf(pos));stick.setOwner(owner);
            stick.setItem(new ItemStack(Stacks.ic("dynamite_sticky")));stick.fuse=chain?5:40;
            if(world.addFreshEntity(stick)){
                world.removeBlock(pos,false);
                world.playSound(null,pos,SoundEvents.TNT_PRIMED,SoundSource.BLOCKS,1,1);
            }
        }
        @Override protected void onPlace(BlockState state,Level world,BlockPos pos,BlockState old,boolean moved){
            if(world instanceof ServerLevel level&&level.hasNeighborSignal(pos))light(level,pos,null,false);
        }
        @Override protected void neighborChanged(BlockState s,Level level,BlockPos pos,Block block,Orientation dir,boolean moved){
            if(!(level instanceof ServerLevel server))return;
            if(level.hasNeighborSignal(pos))light(server,pos,null,false);
            else if(!supported(level,pos,s.getValue(SIDE))){
                level.removeBlock(pos,false);Block.popResource(level,pos,new ItemStack(Stacks.ic("dynamite")));
            }
        }
        @Override public boolean onDestroyedByPlayer(BlockState state,Level world,BlockPos pos,Player user,ItemStack tool,boolean harvest,FluidState fluid){
            if(world instanceof ServerLevel server)light(server,pos,user,false);return false;
        }
        @Override public boolean canDropFromExplosion(BlockState state,BlockGetter world,BlockPos pos,Explosion explosion){return false;}
        @Override public void onBlockExploded(BlockState s,ServerLevel world,BlockPos pos,Explosion explosion){light(world,pos,null,true);}
    }
    public static final class Flying extends ThrowableItemProjectile {
        private int fuse=100;
        private BlockPos stuck;
        public Flying(EntityType<? extends Flying> type,Level world){super(type,world);}
        @Override protected Item getDefaultItem(){return Stacks.ic(getType()==Explosives.STICKY.get()?"dynamite_sticky":"dynamite");}
        public int fuse(){return fuse;}
        @Override public void tick(){
            baseTick();
            var world=level();var motion=getDeltaMovement();var origin=position();
            if(fuse--<=0){
                discard();
                if(world instanceof ServerLevel server)IndustrialBlast.point(server,origin,this,getOwner());
                return;
            }
            if(world.isClientSide()&&fuse<100&&(fuse&1)==0)world.addParticle(ParticleTypes.SMOKE,origin.x,origin.y+.5,origin.z,0,0,0);
            if(stuck!=null&&!world.isEmptyBlock(stuck)){
                fuse-=3;setDeltaMovement(Vec3.ZERO);return;
            }
            stuck=null;
            var end=origin.add(motion);
            var hit=world.clip(new ClipContext(origin,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,this));
            if(hit.getType()==HitResult.Type.BLOCK){
                setPos(hit.getLocation().subtract(motion.normalize().scale(.05)));
                if(getItem().is(Stacks.ic("dynamite_sticky")))stuck=hit.getBlockPos();
                motion=motion.multiply(.75-random.nextFloat(),-.3,.75-random.nextFloat());
            }else setPos(end);
            setYRot((float)Math.toDegrees(Math.atan2(motion.x,motion.z)));
            setXRot((float)Math.toDegrees(Math.atan2(motion.y,motion.horizontalDistance())));
            boolean wet=isInWater();
            if(wet)fuse=Math.clamp((long)fuse+2000,0,Integer.MAX_VALUE);
            setDeltaMovement(motion.scale(wet?.75:.98).add(0,-.04,0));
        }
        @Override protected void addAdditionalSaveData(ValueOutput out){
            super.addAdditionalSaveData(out);out.putInt("FuseTicks",fuse);if(stuck!=null)out.store("Stuck",BlockPos.CODEC,stuck);
        }
        @Override protected void readAdditionalSaveData(ValueInput in){
            super.readAdditionalSaveData(in);fuse=in.getIntOr("FuseTicks",100);stuck=in.read("Stuck",BlockPos.CODEC).orElse(null);
        }
    }
}
