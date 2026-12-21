package industry.ic2;

import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.shapes.*;

final class MachineBlock extends BaseEntityBlock implements WorldlyContainerHolder {
    final String id;
    final boolean industrial;
    private final Content content;
    private static final VoxelShape PAD=Block.box(0,0,0,16,15,16),SAFE=Block.box(1,0,1,15,16,15);

    MachineBlock(Properties p, Content content, String id) {
        super(p);
        this.id=id;
        industrial=content.namespace.equals("ic2");
        this.content=content;
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.LIT,false)
            .setValue(BlockStateProperties.FACING,Direction.NORTH));
    }
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        if(id.equals("luminator_flat"))return FieldDevice.lamp(state.getValue(BlockStateProperties.FACING));
        if(id.startsWith("chargepad_"))return PAD;
        if(id.equals("personal_chest"))return SAFE;
        return super.getShape(state,level,pos,ctx);
    }
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {return content.create(pos,state);}
    public WorldlyContainer getContainer(BlockState s,LevelAccessor level,BlockPos pos) {
        return level.getBlockEntity(pos) instanceof Machine m?m.inventoryEndpoint():null;
    }
    protected void onPlace(BlockState state,Level level,BlockPos pos,BlockState old,boolean moved) {
        if(!level.isClientSide() && (old.getBlock()!=this||old.getValue(BlockStateProperties.FACING)!=state.getValue(BlockStateProperties.FACING)))EnergyGrid.invalidate(level,pos);
    }
    protected void affectNeighborsAfterRemoval(BlockState state,ServerLevel level,BlockPos pos,boolean moved) {
        ActiveChunks.removed(level,pos);
        EnergyGrid.invalidate(level,pos);
    }
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if(!level.isClientSide())return createTickerHelper(type,content.type(),Machine::tick);
        if(!state.getValue(BlockStateProperties.LIT))return null;
        return switch(id){
            case "nuclear_reactor"->createTickerHelper(type,content.type(),Reactor::clientTick);
            case "teleporter"->createTickerHelper(type,content.type(),Teleporter::clientTick);
            default->null;
        };
    }
    protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(BlockStateProperties.LIT,BlockStateProperties.FACING);
    }
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        if(id.equals("reactor_chamber")&&Reactor.adjacentCores(ctx.getLevel(),ctx.getClickedPos())!=1)return null;
        var face=ctx.getHorizontalDirection().getOpposite();
        var spec=MachineSpec.forBlock(id);
        if(industrial&&ctx.getPlayer()!=null){
            var look=ctx.getPlayer().getLookAngle();double best=Double.NEGATIVE_INFINITY;
            for(var side:Direction.values())if(spec.canFace(side)){
                double score=-side.getStepX()*look.x-side.getStepY()*look.y-side.getStepZ()*look.z;
                if(score>best){best=score;face=side;}
            }
        }
        if(id.equals("luminator_flat")){
            face=ctx.getClickedFace();
            if(!FieldDevice.supported(ctx.getLevel(),ctx.getClickedPos(),face))return null;
        }
        return defaultBlockState().setValue(BlockStateProperties.FACING,MachineSpec.forBlock(id).canFace(face)?face:Direction.NORTH);
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,net.minecraft.world.entity.LivingEntity owner,ItemStack item) {
        super.setPlacedBy(level,pos,state,owner,item);
        if(!level.isClientSide()&&level.getBlockEntity(pos) instanceof Machine block)block.placed(owner,item);
    }
    @Override protected java.util.List<ItemStack> getDrops(BlockState state,LootParams.Builder loot){
        var tool=loot.getOptionalParameter(LootContextParams.TOOL);
        if(industrial&&tool!=null&&(tool.is(Stacks.ic("wrench_new"))||Balance.IGNORE_WRENCH.get()&&MachineSpec.forBlock(id).tool().equals("Wrench"))
                &&loot.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof Machine m){
            var result=new ItemStack(asItem());m.adjustDrop(result,true);return new java.util.ArrayList<>(java.util.List.of(result));
        }
        var items=super.getDrops(state,loot);
        if(loot.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof Machine machine)
            for(var stack:items)if(stack.is(asItem()))machine.adjustDrop(stack,false);
        return items;
    }
    @Override protected void neighborChanged(BlockState s,Level level,BlockPos pos,Block neighbor,net.minecraft.world.level.redstone.Orientation dir,boolean moved){
        super.neighborChanged(s,level,pos,neighbor,dir,moved);
        if(id.equals("luminator_flat")&&!level.isClientSide()&&!FieldDevice.supported(level,pos,s.getValue(BlockStateProperties.FACING)))level.destroyBlock(pos,true);
        if(level instanceof ServerLevel server&&id.equals("reactor_chamber")
            &&Reactor.adjacentCores(level,pos)==0&&level.removeBlock(pos,false))
            Block.popResource(server,pos,new ItemStack(asItem()));
    }
    @Override protected void entityInside(BlockState s,Level level,BlockPos pos,net.minecraft.world.entity.Entity entity,
        net.minecraft.world.entity.InsideBlockEffectApplier effects,boolean contact){
        if(!level.isClientSide()&&id.equals("luminator_flat")&&s.getValue(BlockStateProperties.LIT))FieldDevice.touch(entity);
    }
    @Override public boolean onDestroyedByPlayer(BlockState state,Level world,BlockPos pos,Player user,ItemStack tool,boolean harvest,net.minecraft.world.level.material.FluidState fluid){
        if(id.equals("itnt")){
            if(world instanceof ServerLevel server&&world.getBlockEntity(pos) instanceof Explosives charge)charge.light(server,false);
            return false;
        }
        if(world.getBlockEntity(pos) instanceof Trade trade&&!trade.canRemove(user))return false;
        return super.onDestroyedByPlayer(state,world,pos,user,tool,harvest,fluid);
    }
    @Override public boolean canEntityDestroy(BlockState s,BlockGetter world,BlockPos pos,net.minecraft.world.entity.Entity entity){
        if(id.equals("teleporter")&&(entity instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon
            ||entity instanceof net.minecraft.world.entity.boss.wither.WitherBoss))return false;
        return !(world.getBlockEntity(pos) instanceof Trade)&&super.canEntityDestroy(s,world,pos,entity);
    }
    @Override public boolean canDropFromExplosion(BlockState state,BlockGetter world,BlockPos pos,Explosion explosion){
        return !id.equals("itnt")&&!id.equals("nuke")&&super.canDropFromExplosion(state,world,pos,explosion);
    }
    @Override public void onBlockExploded(BlockState s,ServerLevel world,BlockPos pos,Explosion explosion){
        if(world.getBlockEntity(pos) instanceof Explosives charge&&charge.light(world,true))return;
        super.onBlockExploded(s,world,pos,explosion);
    }
    @Override public boolean onCaughtFire(BlockState s,Level level,BlockPos pos,Direction face,net.minecraft.world.entity.LivingEntity igniter,ItemStack item){
        if(level instanceof ServerLevel world&&world.getBlockEntity(pos) instanceof Explosives charge)return charge.light(world,false);
        return super.onCaughtFire(s,level,pos,face,igniter,item);
    }
    @Override protected void onProjectileHit(Level level,BlockState s,BlockHitResult hit,net.minecraft.world.entity.projectile.Projectile projectile){
        if(level instanceof ServerLevel world&&projectile instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow
                &&projectile.isOnFire()&&projectile.mayInteract(world,hit.getBlockPos())
                &&world.getBlockEntity(hit.getBlockPos()) instanceof Explosives charge)charge.light(world,false);
        else super.onProjectileHit(level,s,hit,projectile);
    }
    @Override protected void attack(BlockState s,Level level,BlockPos pos,Player user) {
        if(level instanceof ServerLevel world&&world.getBlockEntity(pos) instanceof Barrel barrel){barrel.detach(world);return;}
        super.attack(s,level,pos,user);
    }
    protected BlockState rotate(BlockState state,Rotation rotation) {
        var key=BlockStateProperties.FACING;
        return state.setValue(key,rotation.rotate(state.getValue(key)));
    }
    protected BlockState mirror(BlockState state,Mirror mirror) {
        return rotate(state,mirror.getRotation(state.getValue(BlockStateProperties.FACING)));
    }
    protected InteractionResult useItemOn(ItemStack stack, BlockState s, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if((id.equals("nuclear_reactor")||id.equals("reactor_chamber"))&&stack.is(Stacks.ic("reactor_chamber")))return InteractionResult.PASS;
        if(level.getBlockEntity(pos) instanceof Terraformer terra&&terra.interact(player,hand))return InteractionResult.SUCCESS;
        if(level.getBlockEntity(pos) instanceof Barrel barrel&&barrel.use(player,hand,hit.getDirection()))return InteractionResult.SUCCESS;
        if((id.equals("itnt")||id.equals("nuke"))&&(stack.is(Items.FIRE_CHARGE)||stack.is(Items.FLINT_AND_STEEL))){
            if(level instanceof ServerLevel world&&world.getBlockEntity(pos) instanceof Explosives charge&&charge.light(world,false)){
                if(stack.is(Items.FIRE_CHARGE))stack.consume(1,player);else stack.hurtAndBreak(1,player,hand);
            }
            return InteractionResult.SUCCESS;
        }
        if(id.equals("trade_o_mat")&&stack.is(Stacks.ic("remote_interface_upgrade"))&&level.getBlockEntity(pos) instanceof Trade trade&&!trade.wireless()){
            if(!level.isClientSide()&&trade.wireless(player))stack.consume(1,player);
            return InteractionResult.SUCCESS;
        }
        if(id.equals("teleporter")&&stack.is(Stacks.ic("frequency_transmitter"))){
            if(level instanceof ServerLevel world&&world.getBlockEntity(pos) instanceof Teleporter t)t.connect(world,player,stack);
            return InteractionResult.SUCCESS;
        }
        if(id.equals("luminator_flat")&&Charge.spec(stack)!=null){
            if(level instanceof ServerLevel&&level.getBlockEntity(pos) instanceof FieldDevice lamp)lamp.toggle(stack);
            return InteractionResult.SUCCESS;
        }
        if (BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals("buildcraft:wrench")) {
            if (!level.isClientSide()) level.setBlockAndUpdate(pos,rotate(s,Rotation.CLOCKWISE_90));
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof Machine m && m.fluidEndpoint()!=null && m.fluidEndpoint().capacity()>0 &&
            (stack.is(Items.BUCKET)||Stacks.volume(stack)>0||FluidGear.container(stack)||ClassicCell.vessel(stack))) {
            if (!level.isClientSide()) {
                if(FluidGear.container(stack)||ClassicCell.vessel(stack))FluidCell.exchange(player,hand,level,pos,hit.getDirection());
                else m.fluidEndpoint().bucket(player,hand,stack,hit.getDirection());
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }
    protected boolean hasAnalogOutputSignal(BlockState state){return true;}
    protected int getAnalogOutputSignal(BlockState state,Level level,BlockPos pos,Direction side){
        return level.getBlockEntity(pos) instanceof Machine m?m.analogSignal():0;
    }
    protected boolean isSignalSource(BlockState state){return true;}
    protected int getSignal(BlockState state,BlockGetter level,BlockPos pos,Direction side) {
        return level.getBlockEntity(pos) instanceof Machine m?m.redstoneOutput():0;
    }
    protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof Machine m) {
            if(m instanceof FieldDevice field&&id.equals("luminator_flat")){field.toggle(ItemStack.EMPTY);return InteractionResult.SUCCESS;}
            Machine target=m.endpoint();
            if(m.activate(player))return InteractionResult.SUCCESS;
            if(target==null)return InteractionResult.PASS;
            if (player.isSecondaryUseActive() || Layout.get(target.panel(player))==null) player.sendOverlayMessage(target.status());
            else player.openMenu(target);
        }
        return InteractionResult.SUCCESS;
    }
}
