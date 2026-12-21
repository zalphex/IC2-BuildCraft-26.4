package industry.ic2;

import java.util.Set;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ItemAccessResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.*;
import net.neoforged.neoforge.transfer.item.ItemResource;
import static industry.ic2.Stacks.*;

/** A 1.12 CellType carries either one whole bucket, a recipe material,
 * or measured agricultural doses. None of those types is interchangeable. */
public final class ClassicCell extends Item {
    static final Set<String> TYPES=Set.of("empty_cell","water_cell","lava_cell","air_cell","electrolyzed_water_cell",
        "biofuel_cell","coalfuel_cell","bio_cell","hydrated_coal_cell","weed_ex_cell","hydration_cell");
    final String type,liquid;
    final int limit;
    ClassicCell(String type,Properties p){
        super(p.stacksTo(type.equals("hydration_cell")||type.equals("weed_ex_cell")?1:64));
        this.type=type;
        liquid=switch(type){
            case "water_cell"->"minecraft:water";
            case "lava_cell"->"minecraft:lava";
            case "air_cell"->"ic2:air";
            default->"";
        };
        limit=type.equals("hydration_cell")?10000:type.equals("weed_ex_cell")?64:0;
    }
    static boolean vessel(ItemStack s){
        return s.getItem() instanceof ClassicCell c&&(!c.liquid.isEmpty()||c.type.equals("empty_cell"));
    }
    static boolean accepts(String fluid){
        return fluid.equals("minecraft:water")||fluid.equals("minecraft:lava")||fluid.equals("ic2:air");
    }
    static ItemStack filledCell(String liquid){
        return accepts(liquid)?of("ic2:"+liquid.substring(liquid.indexOf(':')+1)+"_cell"):ItemStack.EMPTY;
    }
    static final class Handler extends ItemAccessResourceHandler<FluidResource> {
        Handler(ItemAccess access){super(access,1);}
        @Override protected FluidResource getResourceFrom(ItemResource r,int i){return Transport.fluid(fluid(r.toStack()));}
        @Override protected int getAmountFrom(ItemResource r,int i){return volume(r.toStack());}
        @Override protected int getCapacity(int i,FluidResource resource){return 1000;}
        @Override public boolean isValid(int i,FluidResource resource){
            return resource.isComponentsPatchEmpty()&&accepts(Transport.id(resource));
        }
        @Override protected ItemResource update(ItemResource source,int slot,FluidResource resource,int n){
            if(n==0)return ItemResource.of(of("ic2:empty_cell"));
            if(n!=1000)return ItemResource.EMPTY;
            return ItemResource.of(filledCell(Transport.id(resource)));
        }
    }
    public int remaining(ItemStack s){return Math.clamp((long)limit-data(s).getIntOr("ic2_used",0),0,limit);}
    @Override public boolean isBarVisible(ItemStack s){return limit>0&&remaining(s)<limit;}
    @Override public int getBarWidth(ItemStack s){return limit==0?13:Math.round(13f*remaining(s)/limit);}
    @Override public int getBarColor(ItemStack s){return type.equals("weed_ex_cell")?0x4ab449:0x358edd;}
    public boolean tend(ItemStack s,Crop crop,boolean manual,boolean consume){
        if(type.equals("water_cell")){
            if(crop.water()>=10)return false;
            return crop.hydrate(10-crop.water())>0;
        }
        int left=remaining(s);
        if(left<=0)return false;
        int n=0;
        if(type.equals("weed_ex_cell")){
            if(crop.weedEx()+50>(manual?100:150)||crop.treat(50,manual)!=50)return false;
            n=1;
        }else if(type.equals("hydration_cell"))n=crop.hydrate(Math.min(manual?200:180,left));
        if(n==0)return false;
        if(consume){
            int usage=limit-left+n;
            if(usage>=limit)s.shrink(1);else update(s,t->t.putInt("ic2_used",usage));
        }
        return true;
    }
    @Override public InteractionResult onItemUseFirst(ItemStack stack,UseOnContext ctx){
        var level=ctx.getLevel();var user=ctx.getPlayer();
        if(user==null)return InteractionResult.PASS;
        if((limit>0||type.equals("water_cell"))&&level.getBlockEntity(ctx.getClickedPos()) instanceof Crop crop){
            if(!user.mayUseItemAt(ctx.getClickedPos(),ctx.getClickedFace(),stack))return InteractionResult.FAIL;
            if(level.isClientSide()||tend(stack,crop,true,!user.hasInfiniteMaterials()))return InteractionResult.SUCCESS;
            return InteractionResult.FAIL;
        }
        return InteractionResult.PASS;
    }
    @Override public InteractionResult useOn(UseOnContext ctx){
        var user=ctx.getPlayer();var level=ctx.getLevel();
        if(user==null||!vessel(ctx.getItemInHand())
            ||level.getCapability(Capabilities.Fluid.BLOCK,ctx.getClickedPos(),ctx.getClickedFace())==null)return InteractionResult.PASS;
        if(level.isClientSide()||FluidCell.exchange(user,ctx.getHand(),level,ctx.getClickedPos(),ctx.getClickedFace()))
            return InteractionResult.SUCCESS;
        return InteractionResult.PASS;
    }
    @Override public InteractionResult use(Level level,Player player,InteractionHand hand){
        if(!type.equals("empty_cell"))return InteractionResult.PASS;
        var hit=getPlayerPOVHitResult(level,player,ClipContext.Fluid.SOURCE_ONLY);
        if(hit.getType()!=HitResult.Type.BLOCK)return InteractionResult.PASS;
        var pos=hit.getBlockPos();var face=hit.getDirection();
        var fluid=level.getFluidState(pos);
        if(!fluid.isSource()||!fluid.is(Fluids.WATER)&&!fluid.is(Fluids.LAVA))return InteractionResult.PASS;
        if(!(level instanceof ServerLevel server))return InteractionResult.SUCCESS;
        if(!player.mayInteract(server,pos)||!player.mayUseItemAt(pos,face,player.getItemInHand(hand)))return InteractionResult.FAIL;
        var access=ItemAccess.forPlayerInteraction(player,hand).oneByOne();
        var port=access.getCapability(Capabilities.Fluid.ITEM);
        if(port!=null&&!FluidUtil.tryPickupFluid(port,player,level,pos,face,null).isEmpty())return InteractionResult.SUCCESS;
        return InteractionResult.PASS;
    }
}
