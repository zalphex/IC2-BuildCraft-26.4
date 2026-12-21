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


import com.mojang.authlib.GameProfile;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.dispenser.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.neoforged.neoforge.common.IShearable;
import net.neoforged.neoforge.common.util.*;
import net.neoforged.neoforge.event.EventHooks;
import static net.minecraft.world.InteractionHand.MAIN_HAND;

/** An item reaching an open striped end can perform a world interaction. Returns travel back
 * through the same pipe. Pipe extension and retraction move the complete block entity once. */
public final class Stripes extends ItemDuct {
    private static final GameProfile PROFILE=new GameProfile(UUID.fromString("da4bd1b8-b3c3-4816-b1ea-0bf915eb1821"),"[BuildCraft]");
    private long paid;
    private ItemStack requested=ItemStack.EMPTY;
    Stripes(BlockPos pos,BlockState s){super(pos,s);limit=256*MJ;}
    @Override public boolean drawsPower(){return true;}
    @Override public long demand(){return limit-micro;}
    @Override public long accept(long offered,boolean simulate){
        long n=Math.clamp(offered,0L,demand());
        if(n>0&&!simulate){micro+=n;changed();}
        return n;
    }
    private void sendBack(ItemStack item){
        if(!item.isEmpty())force(item,selected,.02);
    }
    private FakePlayer actor(ServerLevel w){
        var player=FakePlayerFactory.get(w,PROFILE);
        player.snapTo(Vec3.atCenterOf(worldPosition),selected.getAxis().isVertical()?0:selected.toYRot(),-90*selected.getStepY());
        return player;
    }
    @Override protected boolean flow(ServerLevel w){
        if(!valid(selected)){
            Direction d=soleOpening();
            select(d!=null&&!blocked(d)?d:null);paid=0;
        }
        boolean running=mine(w);
        boolean traffic=super.flow(w);
        if(!requested.isEmpty()){
            var request=requested;requested=ItemStack.EMPTY;
            move(w,request);return true;
        }
        return running||traffic;
    }
    private boolean mine(ServerLevel w){
        if(selected==null||micro==0&&paid==0)return false;
        BlockPos p=worldPosition.relative(selected);
        if(!w.isLoaded(p))return false;
        long cost=Works.cost(w,p);
        if(cost<=0)return false;
        if(paid<cost){
            long n=Math.min(Math.min(micro,10*MJ),cost-paid);
            if(n<=0)return false;
            paid+=n;micro-=n;changed();
            if(!w.isEmptyBlock(p))w.destroyBlockProgress(p.hashCode(),p,(int)(paid*9/cost));
            if(!w.isEmptyBlock(p))active(w);
            return true;
        }
        paid=0;changed();
        w.destroyBlockProgress(p.hashCode(),p,-1);
        var carts=w.getEntitiesOfClass(AbstractMinecart.class,new AABB(p));
        if(!carts.isEmpty()&&w.mayInteract(actor(w),p)){
            var cart=carts.get(w.getRandom().nextInt(carts.size()));
            if(cart instanceof Container bin)for(int i=0;i<bin.getContainerSize();i++)sendBack(bin.removeItemNoUpdate(i));
            var item=cart.getPickResult();cart.discard();if(item!=null)sendBack(item);active(w);return true;
        }
        var drops=Works.harvest(w,p,false);if(drops==null)return false;
        for(var item:drops)sendBack(item);
        active(w);return true;
    }
    @Override protected void drop(ServerLevel w,ItemStack stack,Direction motion,double speed){
        if(selected==null){super.drop(w,stack,motion,speed);return;}
        var p=worldPosition.relative(selected);
        if(!w.isLoaded(p)){sendBack(stack);return;}
        if(stack.getItem() instanceof Brush.PipeItem&&Duct.spec(Stacks.path(stack)).flow()==Flow.ITEM){
            if(requested.isEmpty())requested=stack;else sendBack(stack);
            return;
        }
        var user=actor(w);
        if(!w.mayInteract(user,p)){sendBack(stack);return;}
        var inv=user.getInventory();inv.clearContent();
        user.setItemInHand(MAIN_HAND,stack.copy());
        try{
            if(use(w,p,user)){
                for(int i=0;i<inv.getContainerSize();i++)sendBack(inv.removeItemNoUpdate(i));
                active(w);return;
            }
        }finally{inv.clearContent();}
        super.drop(w,stack,motion,speed);
    }
    private boolean click(FakePlayer user,BlockPos p,Direction d){
        if(!user.level().mayInteract(user,p))return false;
        var hit=new BlockHitResult(Vec3.atCenterOf(p).relative(d,.5),d,p,false);
        return user.getMainHandItem().useOn(new UseOnContext(user,MAIN_HAND,hit)).consumesAction();
    }
    private boolean use(ServerLevel w,BlockPos p,FakePlayer user){
        var stack=user.getMainHandItem();var state=w.getBlockState(p);
        if(stack.getItem() instanceof BlockItem seed&&seed.getBlock() instanceof CropBlock){
            if(click(user,p.below(),Direction.UP)||click(user,p,Direction.UP))return true;
        }
        if(stack.is(Items.SHEARS)&&state.getBlock() instanceof IShearable plant&&plant.isShearable(user,stack,w,p)){
            if(!Mining.permitted(w,p,state))return false;
            var drops=plant.onSheared(user,stack,w,p);
            stack.hurtAndBreak(1,user,MAIN_HAND);
            w.setBlock(p,Blocks.AIR.defaultBlockState(),11);
            for(var item:drops)sendBack(item);
            return true;
        }
        if(Stacks.matches(stack,"#minecraft:hoes")&&(click(user,p,Direction.UP)||selected!=Direction.UP&&click(user,p.below(),Direction.UP)))return true;
        var nearby=w.getEntitiesOfClass(LivingEntity.class,new AABB(p),e->!(e instanceof Player));
        if(!nearby.isEmpty()){
            int start=w.getRandom().nextInt(nearby.size());
            for(int i=0;i<nearby.size();i++){
                var e=nearby.get((start+i)%nearby.size());
                if(user.interactOn(e,MAIN_HAND,Vec3.ZERO).consumesAction())return true;
            }
        }
        var behavior=stack.get(DataComponents.DISPENSE_BEHAVIOR);
        if(behavior!=null&&!behavior.is(net.minecraft.resources.Identifier.withDefaultNamespace("default"))&&!behavior.value().isEmpty()&&stack.isItemEnabled(w.enabledFeatures())){
            var s=Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING,selected);
            var inventory=new DispenserBlockEntity(worldPosition,s);
            inventory.setLevel(w);
            var source=new BlockSource(w,worldPosition,s,inventory);
            var left=DispenseBehavior.dispense(behavior.value(),source,stack);
            user.setItemInHand(MAIN_HAND,left);
            for(int i=0;i<inventory.getContainerSize();i++)sendBack(inventory.removeItemNoUpdate(i));
            return true;
        }
        if(stack.getItem() instanceof BlockItem&&state.isAir()){
            click(user,p,selected);return true;
        }
        return false;
    }
    private boolean canRetract(Direction d){
        if(!(pipe(d) instanceof ItemDuct duct)||!duct.connected(d.getOpposite()))return false;
        int n=0;
        for(var side:ALL)if(duct.connected(side)&&(duct.pipe(side)==null||++n>2))return false;
        return true;
    }
    private void move(ServerLevel w,ItemStack stack){
        Direction d=selected;
        boolean retract=stack.is(item("void_transport_pipe"));
        if(retract){
            d=selected.getOpposite();
            if(!canRetract(d)){
                List<Direction> options=new ArrayList<>(4);
                for(var t:ALL)if(t.getAxis()!=d.getAxis()&&canRetract(t))options.add(t);
                if(options.isEmpty()){sendBack(stack);return;}
                d=options.get(w.getRandom().nextInt(options.size()));
            }
        }
        var pos=worldPosition.relative(d);var target=w.getBlockState(pos);
        var user=actor(w);
        if(!w.isLoaded(pos)||!w.getWorldBorder().isWithinBounds(pos)||!w.mayInteract(user,pos)||
            !w.mayInteract(user,worldPosition)||!retract&&!target.canBeReplaced()||
            !Mining.permitted(w,worldPosition,getBlockState())||retract&&!Mining.permitted(w,pos,target)){
            sendBack(stack);return;
        }
        var original=BlockSnapshot.create(w.dimension(),w,worldPosition);
        var dest=BlockSnapshot.create(w.dimension(),w,pos);
        var returns=new ArrayList<ItemStack>();
        var reg=w.registryAccess();
        if(retract){
            var old=pipe(d);returns.add(old.product());old.addDrops(returns);returns.add(stack.copy());
        }else if(stack.getCount()>1)returns.add(stack.copyWithCount(stack.getCount()-1));
        var state=getBlockState().getBlock().defaultBlockState();
        var replacement=retract?Blocks.AIR:((BlockItem)stack.getItem()).getBlock();
        CompoundTag contents=saveCustomOnly(reg);
        boolean success=w.setBlockAndUpdate(worldPosition,replacement.defaultBlockState());
        if(success&&!retract&&w.getBlockEntity(worldPosition) instanceof Duct placed){
            placed.placed(user,stack);placed.owner=owner;placed.placedBy=placedBy;
            success=!EventHooks.onBlockPlace(user,original,d.getOpposite());
        }
        if(success)success=w.setBlockAndUpdate(pos,state)&&!EventHooks.onBlockPlace(user,dest,d.getOpposite());
        if(!success){
            dest.restore();original.restore();
            if(w.getBlockEntity(worldPosition) instanceof Stripes restored)restored.sendBack(stack);
            else Block.popResource(w,worldPosition,stack);
            return;
        }
        if(w.getBlockEntity(pos) instanceof Stripes next){
            next.loadCustomOnly(TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,reg,contents));
            next.selected=retract?d.getOpposite():d;
            next.refresh(w);
            for(var item:returns)next.sendBack(item);
            next.active(w);next.sync();
        }else for(var item:returns)Block.popResource(w,pos,item);
    }
    @Override protected void loadAdditional(ValueInput in){super.loadAdditional(in);paid=Math.max(0L,in.getLongOr("BreakProgress",0));}
    @Override protected void saveAdditional(ValueOutput out){super.saveAdditional(out);out.putLong("BreakProgress",paid);}
}
