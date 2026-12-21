package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;

/** IC2 boats use the 26.4 steering, bubble-column, interpolation and passenger code. */
public final class IndustrialBoat extends Boat {
    private static final DeferredRegister.Entities ENTITIES=DeferredRegister.createEntities("ic2");
    public enum Hull {
        RUBBER,CARBON,ELECTRIC;
        public final String material=name().toLowerCase(Locale.ROOT);
        public final String id=material+"_boat";
        public final DeferredHolder<EntityType<?>,EntityType<IndustrialBoat>> type;
        Hull(){
            type=ENTITIES.registerEntityType(id,(t,w)->new IndustrialBoat(t,w,this),MobCategory.MISC,b->{
                b.sized(1.375f,.5625f).clientTrackingRange(10);
                if(material.equals("electric"))b.fireImmune();
                return b;
            });
        }
    }
    public static final DeferredHolder<EntityType<?>,EntityType<FireproofItem>> DROPPED=ENTITIES.registerEntityType(
        "fireproof_item",FireproofItem::new,MobCategory.MISC,b->b.sized(.25F,.25F).fireImmune().clientTrackingRange(5).updateInterval(1));
    public static final class FireproofItem extends ItemEntity {
        public FireproofItem(EntityType<? extends FireproofItem> type,Level world){super(type,world);}
        @Override public boolean fireImmune(){return true;}
        @Override public void igniteForTicks(int ticks){clearFire();}
        @Override public void tick(){super.tick();clearFire();}
    }
    static void register(IEventBus bus){Hull.values();ENTITIES.register(bus);}
    private static final EquipmentSlot[] PARTS={EquipmentSlot.FEET,EquipmentSlot.LEGS,EquipmentSlot.CHEST,EquipmentSlot.HEAD};
    public final Hull hull;
    private boolean powered,rowing;
    public IndustrialBoat(EntityType<? extends IndustrialBoat> type,Level world,Hull hull){
        super(type,world,()->Stacks.ic(hull.id));this.hull=hull;
    }
    @Override public boolean canBoatInFluid(Holder<Fluid> fluid){
        return fluid.is(FluidTags.WATER)||hull==Hull.ELECTRIC&&fluid.is(FluidTags.LAVA);
    }
    public static boolean motor(Player driver,boolean consume){
        for(var part:PARTS){
            var cell=driver.getItemBySlot(part);
            var spec=Charge.spec(cell);
            if(spec!=null&&spec.supply()&&cell.getCount()==1&&Charge.get(cell)>=4){
                return !consume||Charge.extract(cell,4,Integer.MAX_VALUE,true,true)==4;
            }
        }
        return false;
    }
    @Override public void tick(){
        if(hull==Hull.ELECTRIC){
            clearFire();
            for(var rider:getIndirectPassengers())rider.clearFire();
            powered=getControllingPassenger() instanceof Player p&&Controls.held(p,Controls.FORWARD)&&motor(p,!level().isClientSide());
            rowing=level().isClientSide()&&isLocalInstanceAuthoritative()&&isVehicle();
        }
        super.tick();
        rowing=false;
    }
    @Override public void addDeltaMovement(double x,double y,double z){
        // AbstractBoat.controlBoat adds the horizontal paddle impulse here. Bubble-column impulses are vertical.
        if(rowing&&y==0){
            double factor=powered?1.5:.25;
            x*=factor;z*=factor;
        }
        super.addDeltaMovement(x,y,z);
    }
    @Override protected void checkFallDamage(boolean grounded,BlockState surface,BlockPos pos){
        boolean damage=grounded&&!isPassenger()&&fallDistance>3&&!isRemoved()&&!isInWater()&&surface.getFluidState().isEmpty();
        super.checkFallDamage(grounded,surface,pos);
        if(damage&&level() instanceof ServerLevel server){
            if(server.getGameRules().get(GameRules.ENTITY_DROPS)){
                if(hull==Hull.RUBBER)playSound(SoundEvents.ITEM_PICKUP,16,8);
                spawnAtLocation(server,Stacks.ic(hull==Hull.RUBBER?"broken_rubber_boat":hull.id));
            }
            discard();
        }
    }
    static InteractionResult place(Level level,Player player,InteractionHand hand,String id){
        var hit=Item.getPlayerPOVHitResult(level,player,ClipContext.Fluid.ANY);
        if(hit.getType()!=HitResult.Type.BLOCK)return InteractionResult.PASS;
        var origin=player.getEyePosition();
        var trace=new AABB(origin,hit.getLocation()).inflate(1);
        for(var entity:level.getEntities(player,trace))
            if(entity.isPickable()&&entity.getBoundingBox().inflate(entity.getPickRadius()).contains(origin))return InteractionResult.PASS;
        var s=player.getItemInHand(hand);
        var pos=hit.getBlockPos();
        if(level.getBlockState(pos).is(Blocks.SNOW))pos=pos.below();
        if(!player.mayUseItemAt(pos.above(),hit.getDirection(),s))return InteractionResult.FAIL;
        for(var hull:Hull.values())if(hull.id.equals(id)){
            var boat=new IndustrialBoat(hull.type.get(),level,hull);
            boat.setInitialPos(pos.getX()+.5,pos.getY()+1,pos.getZ()+.5);
            boat.setYRot((Math.floorMod((int)Math.floor(player.getYRot()/90+.5),4)-1)*90);
            if(!level.noCollision(boat,boat.getBoundingBox().deflate(.1)))return InteractionResult.PASS;
            if(level instanceof ServerLevel world){
                if(!world.mayInteract(player,pos)||!world.addFreshEntity(boat))return InteractionResult.FAIL;
                s.consume(1,player);
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }
}
