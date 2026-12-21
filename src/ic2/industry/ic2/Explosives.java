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

import net.minecraft.world.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;

/** The two block explosives use the game's networked fuse and moving block rendering. */
public final class Explosives extends IndustrialMachine {
    private static final DeferredRegister.Entities ENTITIES=DeferredRegister.createEntities("ic2");
    public static final DeferredHolder<EntityType<?>,EntityType<ChargeEntity>> PRIMED=ENTITIES.registerEntityType("itnt",ChargeEntity::new,
        MobCategory.MISC,b->b.sized(.98F,.98F).clientTrackingRange(10).updateInterval(10));
    public static final DeferredHolder<EntityType<?>,EntityType<ChargeEntity>> NUCLEAR=ENTITIES.registerEntityType("nuke",ChargeEntity::new,
        MobCategory.MISC,b->b.sized(.98F,.98F).clientTrackingRange(10).updateInterval(5));
    public static final DeferredHolder<EntityType<?>,EntityType<Dynamite.Flying>> STICKY=ENTITIES.registerEntityType("sticky_dynamite",Dynamite.Flying::new,
        MobCategory.MISC,b->b.sized(.5F,.5F).clientTrackingRange(10).updateInterval(2));
    public static final DeferredHolder<EntityType<?>,EntityType<Dynamite.Flying>> THROWN=ENTITIES.registerEntityType("dynamite",Dynamite.Flying::new,
        MobCategory.MISC,b->b.sized(.5F,.5F).clientTrackingRange(8).updateInterval(2));
    public static final DeferredHolder<EntityType<?>,EntityType<Laser>> LASER=ENTITIES.registerEntityType("mining_laser",Laser::new,
        MobCategory.MISC,b->b.sized(.8F,.8F).clientTrackingRange(10).updateInterval(1).noSave());
    private final boolean nuclear;
    private boolean lit;
    public static final DeferredHolder<EntityType<?>,EntityType<HeatParticle>> PARTICLE=ENTITIES.registerEntityType("particle",HeatParticle::new,
        MobCategory.MISC,b->b.sized(.6F,1.8F).clientTrackingRange(10).updateInterval(1));
    static void register(IEventBus bus){
        ENTITIES.addAlias(net.minecraft.resources.Identifier.parse("ic2:explosive"),PRIMED.getId());
        ENTITIES.addAlias(net.minecraft.resources.Identifier.parse("ic2:laser"),LASER.getId());
        ENTITIES.register(bus);
    }
    Explosives(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);nuclear=id.equals("nuke");
    }
    @Override public Machine endpoint(){return nuclear&&!IC2Profile.classic()?this:null;}
    @Override public int[] getSlotsForFace(Direction side){return nuclear&&!IC2Profile.classic()?new int[]{INPUT,SECOND}:NOTHING;}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack s,Direction face){return false;}
    @Override public boolean canPlaceItem(int slot,ItemStack s){
        if(!nuclear||IC2Profile.classic())return false;
        if(slot==INPUT)return s.is(ic("itnt"));
        return slot==SECOND&&switch(Stacks.id(s)){
            case "ic2:uranium_238","ic2:uranium_block","ic2:small_uranium_235","ic2:uranium_235","ic2:small_plutonium","ic2:plutonium"->true;
            default->false;
        };
    }
    public int gameRadius(){
        if(!nuclear)return 0;
        if(IC2Profile.classic())return 1;
        return getItem(INPUT).getCount()*switch(Stacks.id(getItem(SECOND))){
            case "ic2:uranium_block"->6;case "ic2:uranium_238"->1;
            case "ic2:small_uranium_235","ic2:uranium_235"->2;case "ic2:small_plutonium"->3;case "ic2:plutonium"->4;
            default->0;
        };
    }
    public float strength(){
        if(!nuclear)return 5.5F;
        if(!Balance.NUKES.get())return -1;
        if(IC2Profile.classic())return (float)Math.min(35.0,Balance.NUKE_LIMIT.get());
        var item=getItem(SECOND);
        int n=getItem(INPUT).getCount(),m=item.getCount();
        if(n==0||!getItem(INPUT).is(ic("itnt")))return -1;
        double bonus=switch(Stacks.id(item)){
            case "ic2:small_uranium_235"->n<64?0:Math.pow(m,1.6)/18;
            case "ic2:uranium_235"->n<32?0:Math.pow(m,1.4)/2;
            case "ic2:small_plutonium"->n<32?0:m*m/18.0;
            case "ic2:plutonium"->n<16?0:Math.pow(m,1.8)/2;
            default->0;
        };
        return (float)Math.min(Balance.NUKE_LIMIT.get(),5*Math.cbrt(n)+bonus);
    }
    public boolean light(ServerLevel world,boolean chain){
        if(lit||isRemoved())return false;
        float power=strength();
        if(power<=0)return false;
        int fuse=nuclear?300:60;
        if(!prime(world,worldPosition,getBlockState(),power,gameRadius(),nuclear,chain?world.getRandom().nextInt(fuse/4)+fuse/8:fuse))return false;
        lit=true;clearContent();world.removeBlock(worldPosition,false);
        return true;
    }
    static boolean prime(ServerLevel world,BlockPos pos,BlockState state,float power,int radius,boolean nuclear,int fuse){
        var entity=new ChargeEntity(nuclear?NUCLEAR.get():PRIMED.get(),world);
        entity.setFuse(fuse);
        entity.setBlockState(state);
        entity.power=power;entity.radius=radius;entity.nuke=nuclear;
        entity.setPos(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5);
        var angle=world.getRandom().nextDouble()*Math.TAU;
        entity.setDeltaMovement(-Math.sin(angle)*.02,.2,-Math.cos(angle)*.02);
        if(!world.addFreshEntity(entity))return false;
        world.playSound(null,pos,SoundEvents.TNT_PRIMED,SoundSource.BLOCKS,1,1);return true;
    }
    @Override boolean perform(ServerLevel server){
        boolean signal=powered();if(signal&&aux==0)light(server,false);aux=signal?1:0;return false;
    }
    public static final class ChargeEntity extends PrimedTnt {
        private float power;
        private int radius;
        private boolean nuke;
        public ChargeEntity(EntityType<? extends ChargeEntity> type,Level world){
            super(type,world);nuke=type==NUCLEAR.get();
            setFuse(nuke?300:60);power=nuke?0:5.5F;
            setBlockState(((BlockItem)ic(nuke?"nuke":"itnt")).getBlock().defaultBlockState());
        }
        @Override protected void explode(){
            if(level() instanceof ServerLevel world)IndustrialBlast.detonate(world,position(),this,power,nuke?.05F:.9F,radius);
        }
        @Override public InteractionResult interact(Player user,InteractionHand hand,Vec3 hit){
            var tool=user.getItemInHand(hand);
            if(!nuke||!tool.is(ic("wrench"))&&!tool.is(ic("wrench_new"))&&!tool.is(ic("electric_wrench")))return InteractionResult.PASS;
            if(level() instanceof ServerLevel){
                if(tool.is(ic("electric_wrench"))){if(!Charge.use(tool,100,user))return InteractionResult.FAIL;}
                else tool.hurtAndBreak(1,user,hand);
                discard();
            }
            return InteractionResult.SUCCESS;
        }
        @Override protected void addAdditionalSaveData(ValueOutput out){
            super.addAdditionalSaveData(out);out.putBoolean("Nuke",nuke);out.putFloat("Blast",power);out.putInt("Range",radius);
        }
        @Override protected void readAdditionalSaveData(ValueInput in){
            super.readAdditionalSaveData(in);nuke=in.getBooleanOr("Nuke",nuke);
            power=Math.clamp(in.getFloatOr("Blast",power),0F,60F);radius=Math.clamp(in.getIntOr("Range",0),0,384);
        }
    }
}
