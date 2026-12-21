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

import net.minecraft.network.chat.Component;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.phys.*;

public final class Teleporter extends IndustrialMachine {
    private static final DustParticleOptions BLUE=new DustParticleOptions(0x0000ff,1),GREEN=new DustParticleOptions(0x00ff00,1);
    private static final int TELEPORT_EVENT=1;
    private BlockPos destination;
    private int cooldown;
    private long greenUntil;
    private boolean checkPending;
    Teleporter(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);cursor=Math.floorMod(pos.hashCode(),1024);
    }
    public BlockPos target(){return destination;}
    public int cooldown(){return cooldown;}
    public void link(BlockPos target){
        if(Objects.equals(destination,target))return;
        releaseWorkArea();
        destination=target;checkPending=false;setChanged();
        if(level!=null)level.updateNeighbourForOutputSignal(worldPosition,getBlockState().getBlock());
    }
    @Override public int comparator(){return destination==null?0:15;}
    @Override public Machine endpoint(){return null;}
    public void connect(ServerLevel world,Player user,ItemStack remote){
        var nbt=Stacks.data(remote);var target=nbt.read("ic2_target",BlockPos.CODEC).orElse(null);
        String key;
        if(target==null){
            update(remote,t->{t.store("ic2_target",BlockPos.CODEC,worldPosition);t.putString("ic2_dimension",world.dimension().identifier().toString());});
            key="set";
        }else if(!nbt.getStringOr("ic2_dimension","").equals(world.dimension().identifier().toString()))key="missing";
        else if(target.equals(worldPosition))key="self";
        else if(target.equals(destination))key="linked";
        else if(world.getWorldBorder().isWithinBounds(target)&&world.getBlockEntity(target) instanceof Teleporter port){
            link(target);port.link(worldPosition);key="linked";
        }else{
            update(remote,t->{t.remove("ic2_target");t.remove("ic2_dimension");});key="missing";
        }
        if(user!=null)user.sendOverlayMessage(Component.translatable("ic2.link."+key));
    }
    public static void clear(ItemStack remote,Player user){
        if(!Stacks.data(remote).contains("ic2_target"))return;
        update(remote,t->{t.remove("ic2_target");t.remove("ic2_dimension");});
        if(user!=null)user.sendOverlayMessage(Component.translatable("ic2.link.cleared"));
    }
    private static int cost(ItemStack stack){return stack.isEmpty()?0:100*stack.getCount()/stack.getMaxStackSize();}
    public static int weight(Entity entity){
        int n=switch(entity){
            case ItemEntity item->cost(item.getItem());
            case Animal _,AbstractMinecart _,AbstractBoat _->100;
            case Player player->{
                int w=1000;
                if(Balance.INVENTORY_MASS.get())for(var s:player.getInventory().getNonEquipmentItems())w+=cost(s);
                yield w;
            }
            case Ghast _->2500;
            case WitherBoss _->5000;
            case EnderDragon _->10000;
            case PathfinderMob _->500;
            default->0;
        };
        if(Balance.INVENTORY_MASS.get()&&entity instanceof LivingEntity living)for(var slot:EquipmentSlot.VALUES){
            if(entity instanceof Player&&slot==EquipmentSlot.MAINHAND)continue;
            n+=cost(living.getItemBySlot(slot));
        }
        for(var passenger:entity.getPassengers())n+=weight(passenger);
        return n;
    }
    public static int required(int weight,double distance){return (int)(weight*Math.pow(distance+10,0.7)*5);}
    private Teleporter other(ServerLevel world,boolean transfer){
        checkPending=false;
        if(destination==null)return null;
        if(!world.getWorldBorder().isWithinBounds(destination)||world.isOutsideBuildHeight(destination)){
            link(null);return null;
        }
        // Verify even when the EU cost cannot yet be paid. A distant idle
        // check needs block data only. Transfers also need entity ticking.
        if(ActiveChunks.enabled()){
            if(!(transfer?reach(world,destination):ActiveChunks.prepare(world,net.minecraft.world.level.ChunkPos.pack(destination)))){
                checkPending=true;return null;
            }
        }else if(!transfer&&!world.isLoaded(destination))return null;
        if(world.getBlockEntity(destination) instanceof Teleporter other&&other!=this)return other;
        link(null);return null;
    }
    private boolean transfer(ServerLevel world,Entity user,Teleporter target){
        int weight=weight(user);
        if(weight<=0||user.isRemoved()||destination==null)return false;
        int n=required(weight,Math.sqrt(worldPosition.distSqr(destination)));
        List<IndustrialMachine> batteries=new ArrayList<>(6);
        long total=0;
        for(var d:Mining.SIDES){
            var p=worldPosition.relative(d);
            if(world.isLoaded(p)&&world.getBlockEntity(p) instanceof IndustrialMachine m&&m.storage&&m.energy>0){
                total+=m.energy;batteries.add(m);
            }
        }
        if(n>total)return false;
        while(n>0&&!batteries.isEmpty()){
            int portion=Math.ceilDiv(n,batteries.size());
            var it=batteries.iterator();
            while(it.hasNext()&&n>0){
                var storage=it.next();
                n-=storage.takeEnergy(Math.min(n,portion));
                storage.active(world);
                if(storage.energy==0)it.remove();
            }
        }
        user.teleportTo(destination.getX()+.5,destination.getY()+1.5,destination.getZ()+.5);
        target.cooldown=20;
        target.active(world);
        FactorySounds.play(world,worldPosition,"teleuse");
        world.blockEvent(worldPosition,getBlockState().getBlock(),TELEPORT_EVENT,0);
        world.blockEvent(destination,target.getBlockState().getBlock(),TELEPORT_EVENT,target.cooldown);
        return true;
    }
    private static void particles(Level level,BlockPos pos,DustParticleOptions color,int amount){
        var rng=level.getRandom();
        for(int i=0;i<amount;i++)for(int y=1;y<=2;y++)
            level.addParticle(color,pos.getX()+rng.nextFloat(),pos.getY()+y+rng.nextFloat(),pos.getZ()+rng.nextFloat(),0,0,0);
    }
    static void clientTick(Level level,BlockPos pos,BlockState state,Machine machine){
        if(machine instanceof Teleporter pad)particles(level,pos,level.getGameTime()<pad.greenUntil?GREEN:BLUE,2);
    }
    @Override public boolean triggerEvent(int event,int value){
        if(event!=TELEPORT_EVENT)return super.triggerEvent(event,value);
        if(level!=null&&level.isClientSide()){
            if(value>0)greenUntil=level.getGameTime()+value;
            particles(level,worldPosition,BLUE,20);
        }
        return true;
    }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries){
        var tag=new CompoundTag();
        if(cooldown>0)tag.putInt("Cooldown",cooldown);
        return tag;
    }
    @Override public void handleUpdateTag(ValueInput in){
        if(level!=null)greenUntil=level.getGameTime()+Math.clamp(in.getIntOr("Cooldown",0),0,20);
    }
    @Override boolean perform(ServerLevel server){
        boolean waiting=cooldown>0;
        if(waiting){cooldown--;changed();}
        if(destination==null||!powered())return false;
        if(!waiting){
            var nearby=server.getEntities((Entity)null,new AABB(worldPosition).inflate(1,0,1).expandTowards(0,2,0),
                e->!e.isPassenger()&&!e.isSpectator()&&e.isAlive());
            Entity nearest=null;double best=Double.POSITIVE_INFINITY;
            for(var entity:nearby){
                double d=worldPosition.distToCenterSqr(entity.position());
                if(d<best){best=d;nearest=entity;}
            }
            if(nearest!=null){
                var target=other(server,true);
                if(target!=null)transfer(server,nearest,target);
                return destination!=null;
            }
        }
        if(checkPending||(++cursor&1023)==0)other(server,false);
        return destination!=null;
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);destination=in.read("Destination",BlockPos.CODEC).orElse(null);
        cooldown=in.getIntOr("Cooldown",0);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);if(destination!=null)out.store("Destination",BlockPos.CODEC,destination);out.putInt("Cooldown",cooldown);
    }
}
