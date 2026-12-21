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

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;

public final class FieldDevice extends IndustrialMachine {
    FieldDevice(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);
        if(!id.equals("magnetizer"))dischargeSlot=false;
        if(id.equals("tesla_coil"))cursor=Math.floorMod(pos.hashCode(),32);
    }
    @Override public Machine endpoint(){return id.equals("magnetizer")?this:null;}
    @Override boolean accepts(Direction from){return !id.equals("luminator_flat")||from==facing().getOpposite();}
    public void toggle(ItemStack cell) {
        int added=Charge.extract(cell,10000-energy,1,true,true);
        if(added<=0)mode^=1;
        else energy+=added;
        setChanged();
    }
    static boolean supported(LevelReader world,BlockPos pos,Direction out){
        var support=pos.relative(out.getOpposite());
        if(!world.hasChunkAt(support))return true;
        var state=world.getBlockState(support);
        return state.isFaceSturdy(world,support,out)||state.getBlock() instanceof Conduit
            ||world.getBlockEntity(support) instanceof IndustrialMachine m&&m.sends(out);
    }
    static VoxelShape lamp(Direction side){
        return switch(side){
            case UP -> Block.box(0,0,0,16,1,16);case DOWN -> Block.box(0,15,0,16,16,16);
            case SOUTH -> Block.box(0,0,0,16,16,1);case NORTH -> Block.box(0,0,15,16,16,16);
            case EAST -> Block.box(0,0,0,1,16,16);case WEST -> Block.box(15,0,0,16,16,16);
        };
    }
    static void touch(Entity entity){
        if(entity instanceof Monster)entity.igniteForSeconds(entity.getType().builtInRegistryHolder().is(EntityTypeTags.UNDEAD)?20:10);
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        if(id.equals("luminator_flat"))energy=Math.clamp(in.getIntOr("EU",0),0,10000);
    }
    @Override boolean perform(ServerLevel server){
        if(id.equals("luminator_flat")){
            if(powered()==(mode!=0))return false;
            if(aux==0){
                if(!useEnergy(1))return false;
                aux=4;
            }
            aux--;return true;
        }
        if(!id.equals("tesla_coil")||!powered()||!useEnergy(1))return false;
        int damage=energy/400;
        if(++cursor%32==0&&damage>0){
            for(var entity:server.getEntitiesOfClass(LivingEntity.class,new AABB(worldPosition).inflate(4))){
                if(Protection.sealed(entity)||!entity.hurtServer(server,Protection.damage(server,"electricity"),damage))continue;
                useEnergy(damage*400);
                server.sendParticles(ParticleTypes.ELECTRIC_SPARK,entity.getX(),entity.getY()+.9,entity.getZ(),damage,.5,.75,.5,.02);
                break;
            }
        }
        return true;
    }
    private void boost(ServerLevel world,int count){
        fraction+=2.0/count;
        int cost=(int)(fraction+1E-9);
        if(cost>0){useEnergy(cost);fraction-=cost;}
        active(world);
    }
    public static final class Rail extends FenceBlock {
        private record Ride(long time,double height,boolean lifted){}
        private static final Map<Player,Ride> rides=new WeakHashMap<>();
        Rail(Properties p){super(p);}
        // A post joins a horizontal fence OR facing magnetizers. Full blocks, wall
        // blocks and the backs of machines must leave the vertical shaft clear.
        private BlockState connections(BlockState state,LevelReader level,BlockPos pos){
            int fences=0,drives=0;
            for(var side:Direction.Plane.HORIZONTAL){
                var p=pos.relative(side);
                var neighbour=level.getBlockState(p);
                if(neighbour.getBlock() instanceof FenceBlock)fences|=1<<side.ordinal();
                else if(neighbour.getBlock() instanceof MachineBlock b&&b.industrial&&b.id.equals("magnetizer")
                    &&neighbour.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)==side.getOpposite())
                    drives|=1<<side.ordinal();
            }
            int mask=fences!=0?fences:drives;
            for(var side:Direction.Plane.HORIZONTAL)
                state=state.setValue(PROPERTY_BY_DIRECTION.get(side),(mask&(1<<side.ordinal()))!=0);
            return state;
        }
        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext c){
            return connections(super.getStateForPlacement(c),c.getLevel(),c.getClickedPos());
        }
        @Override protected BlockState updateShape(BlockState old,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction side,
                BlockPos neighbour,BlockState next,net.minecraft.util.RandomSource random){
            var updated=super.updateShape(old,level,ticks,pos,side,neighbour,next,random);
            return side.getAxis().isVertical()?updated:connections(updated,level,pos);
        }
        @Override protected VoxelShape getEntityInsideCollisionShape(BlockState state,BlockGetter world,BlockPos pos,Entity entity){return Shapes.block();}
        private static boolean seek(ServerLevel world,BlockPos pos,List<FieldDevice> list){
            if(!(world.getBlockState(pos).getBlock() instanceof Rail))return false;
            int first=list.size();
            for(var dir:Direction.Plane.HORIZONTAL){
                var p=pos.relative(dir);
                if(!world.isLoaded(p))continue;
                if(world.getBlockState(p).getBlock() instanceof FenceBlock){
                    list.subList(first,list.size()).clear();return false;
                }
                if(world.getBlockEntity(p) instanceof FieldDevice m&&m.id.equals("magnetizer")&&m.facing()==dir.getOpposite()&&m.energy>=2)list.add(m);
            }
            return true;
        }
        @Override protected void entityInside(BlockState s,Level level,BlockPos pos,Entity entity,InsideBlockEffectApplier effects,boolean contact){
            if(!(entity instanceof Player user)||!(level instanceof ServerLevel world)||user.isSpectator())return;
            long now=world.getGameTime();
            Ride previous=rides.get(user);
            if(previous!=null&&previous.time==now)return;
            rides.put(user,new Ride(now,user.getY(),false));
            user.resetFallDistance();
            var engines=new ArrayList<FieldDevice>();
            if(!seek(world,pos,engines))return;
            boolean up=true,down=true;
            for(int n=1;n<=20&&engines.isEmpty()&&(up||down);n++){
                if(down)down=seek(world,pos.below(n),engines);
                if(up)up=seek(world,pos.above(n),engines);
            }
            if(engines.isEmpty())return;
            for(var m:engines)m.boost(world,engines.size());
            if(user.isShiftKeyDown())return;
            var shoes=user.getItemBySlot(EquipmentSlot.FEET);
            boolean metal=shoes.is(Items.IRON_BOOTS)||shoes.is(Items.CHAINMAIL_BOOTS)||shoes.is(Items.GOLDEN_BOOTS)
                ||shoes.is(Items.COPPER_BOOTS)||shoes.is(Items.NETHERITE_BOOTS)
                ||Protection.metal(shoes);
            var motion=user.getDeltaMovement();
            // Inside-block effects now run after gravity, including a downward velocity
            // on a stationary player. Reconstruct the actual rise from server positions.
            double rise=user.onGround()?Math.max(0,motion.y):motion.y;
            if(previous!=null&&previous.time==now-1&&previous.lifted){
                double moved=user.getY()-previous.height;
                if(moved>0&&moved<=1.51)rise=Math.max(rise,moved);
            }
            rides.put(user,new Ride(now,user.getY(),true));
            double dy=rise+.075;
            if(dy>0)dy*=1.03;
            user.setDeltaMovement(motion.x,Math.min(Controls.alt(user)?.1:metal?1.5:.5,dy),motion.z);
            if(user instanceof net.minecraft.server.level.ServerPlayer server){
                server.connection.resetFlyingTicks();
                server.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(user));
            }
        }
    }
}
