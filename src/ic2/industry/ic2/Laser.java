package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.*;
import net.minecraft.world.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import static industry.ic2.Stacks.*;

/** A one-block-per-tick bolt. Glass transmits the beam. Super-heat consults the current smelting recipes. */
public final class Laser extends Projectile {
    private static final String[] NAME={"mining","lowFocus","longRange","horizontal","superHeat","scatter","explosive","3x3"};
    private static final int[] COST={1250,100,5000,3000,2500,10000,5000,3000};
    private static final int[] POWER={5,5,20,5,8,12,12,5};
    private static final String[] SOUND={"mininglaser","mininglaserlowfocus","mininglaserlongrange","mininglaser",
        "mininglaser","mininglaserscatter","mininglaserexplosive","mininglaser"};
    private float power;
    private int range,remaining;
    private boolean smelt,explode;
    public Laser(EntityType<? extends Laser> type,Level world){super(type,world);}
    @Override protected void defineSynchedData(SynchedEntityData.Builder data){}
    public static int mode(ItemStack laser){return data(laser).getIntOr("laserSetting",0)&7;}
    public static Component label(ItemStack stack){return Component.translatable("ic2.tooltip.mode",Component.translatable("ic2.tooltip.mode."+NAME[mode(stack)]));}
    public static void select(ItemStack stack,int mode){update(stack,t->t.putInt("laserSetting",mode&7));}
    static InteractionResult onBlock(UseOnContext ctx){
        var player=ctx.getPlayer();var item=ctx.getItemInHand();int n=mode(item);
        if(player==null||Controls.mode(player)||n!=3&&n!=7)return InteractionResult.PASS;
        if(ctx.getLevel() instanceof ServerLevel level)return fire(level,player,item,ctx.getClickedPos());
        return InteractionResult.SUCCESS;
    }
    static InteractionResult use(Level world,Player p,ItemStack s){
        if(world instanceof ServerLevel server){
            if(Controls.mode(p)){select(s,mode(s)+1);p.sendOverlayMessage(label(s));}
            else return fire(server,p,s,null);
        }
        return InteractionResult.SUCCESS;
    }
    public static InteractionResult fire(ServerLevel level,Player player,ItemStack item,BlockPos target){
        if(player.isSpectator()||!item.is(ic("mining_laser")))return InteractionResult.FAIL;
        int n=mode(item);
        var look=player.getLookAngle();var eye=player.getEyePosition();
        boolean aligned=n==3||n==7;
        boolean vertical=Math.abs(look.y)>=1/Math.sqrt(2);
        if(aligned){
            if(target==null)return InteractionResult.PASS;
            if(vertical&&n==3){
                player.sendOverlayMessage(Component.translatable("ic2.laser.steep"));return InteractionResult.FAIL;
            }
        }
        if(!Charge.use(item,COST[n],player))return InteractionResult.FAIL;
        if(aligned){
            Vec3 a,b;
            if(vertical){
                look=new Vec3(0,Math.signum(look.y),0);eye=new Vec3(target.getX()+.5,eye.y,target.getZ()+.5);
                a=new Vec3(1,0,0);b=new Vec3(0,0,1);
            }else{
                look=new Vec3(look.x,0,look.z).normalize();eye=new Vec3(eye.x,target.getY()+.5,eye.z);
                a=Math.abs(look.x)>Math.abs(look.z)?new Vec3(0,0,1):new Vec3(1,0,0);
                b=new Vec3(0,1,0);
            }
            if(shoot(level,player,eye,look,n)&&n==7)
                for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)if(x!=0||y!=0)shoot(level,player,eye.add(a.scale(x)).add(b.scale(y)),look,n);
        }else if(n==5){
            var right=look.cross(new Vec3(0,1,0));
            if(right.lengthSqr()<.0001){
                double angle=Math.toRadians(player.getYRot())-Math.PI/2;
                right=new Vec3(Math.sin(angle),0,-Math.cos(angle));
            }else right=right.normalize();
            var up=right.cross(look);
            for(int x=-2;x<=2;x++)for(int y=-2;y<=2;y++)
                shoot(level,player,eye,look.scale(8).add(right.scale(x)).add(up.scale(y)).normalize(),n);
        }else shoot(level,player,eye,look,n);
        FactorySounds.play(level,player.blockPosition(),SOUND[n]);
        return InteractionResult.SUCCESS;
    }
    private static boolean shoot(ServerLevel level,Player player,Vec3 start,Vec3 direction,int n){
        var beam=new Laser(Explosives.LASER.get(),level);
        beam.setOwner(player);beam.setPos(start.add(direction.scale(.2)));
        beam.setDeltaMovement(direction);
        beam.power=POWER[n];beam.range=n==1?4:Integer.MAX_VALUE;beam.remaining=n==1?1:Integer.MAX_VALUE;
        beam.explode=n==6;beam.smelt=n==4;
        return level.addFreshEntity(beam);
    }
    private void stop(ServerLevel level){
        if(explode)IndustrialBlast.detonate(level,blockPosition(),5,.85f,0);
        discard();
    }
    @Override public void tick(){
        super.tick();
        var motion=getDeltaMovement();var origin=position();var next=origin.add(motion);
        if(!(level() instanceof ServerLevel world)){setPos(next);return;}
        if(range<1||power<=0||remaining<=0){stop(world);return;}
        if(!world.isLoaded(BlockPos.containing(next))||!world.getWorldBorder().isWithinBounds(BlockPos.containing(next))){discard();return;}
        var hit=world.clip(new ClipContext(origin,next,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,this));
        var end=hit.getType()==HitResult.Type.MISS?next:hit.getLocation();
        Entity target=null;double closest=Double.POSITIVE_INFINITY;
        var owner=getOwner();
        for(var e:world.getEntities(this,getBoundingBox().expandTowards(motion).inflate(1))){
            if(!e.canBeHitByProjectile()||e==owner&&tickCount<5||e instanceof Laser)continue;
            var at=e.getBoundingBox().inflate(.3).clip(origin,end);
            if(at.isPresent()){
                double dist=origin.distanceToSqr(at.get());if(dist<closest){closest=dist;target=e;}
            }
        }
        if(target!=null||hit.getType()==HitResult.Type.BLOCK){
            HitResult impact=target==null?hit:new EntityHitResult(target);
            if(NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.ProjectileImpactEvent(this,impact)).isCanceled()){discard();return;}
            if(explode){stop(world);return;}
            if(target!=null){
                int damage=(int)power;
                if(damage>0&&!(owner instanceof Player p&&target instanceof Player victim&&!p.canHarmPlayer(victim))){
                    target.igniteForSeconds(damage*(smelt?2:1));
                    var type=world.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DamageTypes.ARROW);
                    target.hurtServer(world,new DamageSource(type,this,owner),damage);
                }
                discard();return;
            }
            if(!hit(world,hit.getBlockPos(),owner))power-=.5f;
        }else power-=.5f;
        if(!isRemoved()){
            setPos(next);range--;
            if(isInWater()||world.getFluidState(blockPosition()).is(FluidTags.WATER))discard();
        }
    }
    private boolean hit(ServerLevel world,BlockPos pos,Entity owner){
        var state=world.getBlockState(pos);
        var player=owner instanceof Player p?p:FakePlayerFactory.getMinecraft(world);
        if(!world.mayInteract(player,pos)||NeoForge.EVENT_BUS.post(new BreakBlockEvent(world,pos,state,player)).isCanceled()||
           world.getBlockState(pos)!=state||world.getBlockEntity(pos) instanceof Trade t&&!t.canRemove(player)){
            discard();return true;
        }
        if(state.isAir()||state.is(Blocks.GLASS)||state.is(Blocks.GLASS_PANE)||state.is(ic("reinforced_glass") instanceof BlockItem glass?glass.getBlock():Blocks.GLASS))return false;
        float hardness=state.getDestroySpeed(world,pos);
        if(hardness<0){discard();return true;}
        power-=hardness/1.5F;
        if(power<0)return true;
        if(world.getBlockEntity(pos) instanceof Explosives charge&&charge.light(world,true)){remaining--;return true;}
        if(state.is(Blocks.TNT)){
            if(TntBlock.prime(world,pos,player,ItemStack.EMPTY))world.removeBlock(pos,false);
            remaining--;return true;
        }
        var drops=Block.getDrops(state,world,pos,world.getBlockEntity(pos),player,ItemStack.EMPTY);
        List<ItemStack> cooked=new ArrayList<>();
        boolean wooden=state.is(BlockTags.LOGS)||state.is(BlockTags.PLANKS)||state.is(BlockTags.WOODEN_FENCES)||
                state.is(BlockTags.WOODEN_DOORS)||state.is(BlockTags.WOODEN_STAIRS)||state.is(BlockTags.WOODEN_SLABS);
        if(smelt&&!wooden){
            for(var drop:drops){
                var input=new SingleRecipeInput(drop);
                world.recipeAccess().getRecipeFor(RecipeType.SMELTING,input,world)
                    .ifPresent(recipe->cooked.add(recipe.value().assemble(input)));
            }
        }
        if(!world.removeBlock(pos,false)){discard();return true;}
        if(!cooked.isEmpty()){
            for(var item:cooked){
                if(item.getItem() instanceof BlockItem block&&world.isEmptyBlock(pos)&&block.getBlock().defaultBlockState().canSurvive(world,pos))
                    world.setBlockAndUpdate(pos,block.getBlock().defaultBlockState());
                else Block.popResource(world,pos,item);
            }
            power=0;
        }else if(!smelt||!wooden){
            for(var drop:drops)if(world.getRandom().nextFloat()<=.9f)Block.popResource(world,pos,drop);
        }
        if(world.isEmptyBlock(pos)&&world.getRandom().nextInt(10)==0&&state.ignitedByLava()&&Blocks.FIRE.defaultBlockState().canSurvive(world,pos))
            world.setBlockAndUpdate(pos,BaseFireBlock.getState(world,pos));
        remaining--;return true;
    }
}
