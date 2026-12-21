package industry.ic2;

import static industry.ic2.Stacks.*;
import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Solid IC2 Classic construction foam. One pellet powers up to thirteen positions. */
public final class ClassicFoam extends Equipment.ToolItem {
    private final int limit;
    ClassicFoam(String id,Properties p){
        super(id,p.stacksTo(1));limit=id.equals("cf_pack")?260:1602;
    }
    public static int capacity(ItemStack s){return s.getItem() instanceof ClassicFoam gear?gear.limit:0;}
    public static int contents(ItemStack s){
        return s.getItem() instanceof ClassicFoam gear?Math.clamp(data(s).getIntOr("ic2_solid_foam",0),0,gear.limit):0;
    }
    public static void store(ItemStack s,int count){
        if(s.getItem() instanceof ClassicFoam gear)update(s,t->{
            if(count<=0)t.remove("ic2_solid_foam");
            else t.putInt("ic2_solid_foam",Math.min(count,gear.limit));
        });
    }
    @Override public boolean isBarVisible(ItemStack s){return true;}
    @Override public int getBarWidth(ItemStack s){return Math.round(13f*contents(s)/limit);}
    @Override public int getBarColor(ItemStack s){return 0xbcbebd;}
    static boolean[] directions(float yaw,float pitch){
        boolean[] allowed={true,true,true,true,true,true};
        yaw=(yaw%360+360)%360;
        if(pitch>=-65&&pitch<=65){
            if(yaw>=300||yaw<=60)allowed[2]=false;
            if(yaw>=30&&yaw<=150)allowed[5]=false;
            if(yaw>=120&&yaw<=240)allowed[3]=false;
            if(yaw>=210&&yaw<=330)allowed[4]=false;
        }
        if(pitch<=-40)allowed[0]=false;
        if(pitch>=40)allowed[1]=false;
        return allowed;
    }
    @Override public InteractionResult useOn(UseOnContext ctx){
        Player player=ctx.getPlayer();
        if(player==null||!id.equals("foam_sprayer"))return super.useOn(ctx);
        ItemStack sprayer=ctx.getItemInHand(),pack=player.getItemBySlot(EquipmentSlot.CHEST);
        boolean fromPack=pack.is(ic("cf_pack"))&&contents(pack)>0;
        if(!fromPack&&contents(sprayer)<100&&!player.hasInfiniteMaterials())return InteractionResult.FAIL;
        if(!(ctx.getLevel() instanceof ServerLevel world))return InteractionResult.SUCCESS;
        var hit=ctx.getClickedPos();var face=ctx.getClickedFace();
        boolean scaffold=world.getBlockState(hit).getBlock() instanceof Scaffold;
        var start=scaffold?hit:hit.relative(face);
        if(spray(world,player,sprayer,start,face,scaffold)==0)return InteractionResult.PASS;
        if(!player.hasInfiniteMaterials()){
            if(fromPack)store(pack,contents(pack)-1);
            else store(sprayer,contents(sprayer)-100);
        }
        return InteractionResult.SUCCESS;
    }
    private static boolean wire(BlockState s){return s.getBlock() instanceof Conduit block&&block.cable;}
    static int spray(ServerLevel w,Player p,ItemStack held,BlockPos start,Direction face,boolean scaffold){
        boolean[] allowed=directions(p.getYRot(),p.getXRot());
        var queue=new ArrayDeque<BlockPos>();var targets=new LinkedHashSet<BlockPos>();
        queue.add(start);
        var all=Direction.values();
        while(!queue.isEmpty()&&targets.size()<13){
            var pos=queue.remove();
            if(targets.contains(pos)||!w.hasChunkAt(pos)||w.isOutsideBuildHeight(pos)||!w.getWorldBorder().isWithinBounds(pos))continue;
            var state=w.getBlockState(pos);
            if(scaffold?!(state.getBlock() instanceof Scaffold):!wire(state)&&!state.canBeReplaced())continue;
            if(!p.mayInteract(w,pos)||!p.mayUseItemAt(pos,face,held))continue;
            targets.add(pos);
            int[] order={0,1,2,3,4,5};
            for(int i=0;i<16;i++){
                int a=w.getRandom().nextInt(6),b=w.getRandom().nextInt(6),temp=order[a];
                order[a]=order[b];order[b]=temp;
            }
            for(int i:order)if(scaffold||allowed[i])queue.add(pos.relative(all[i]));
        }
        int made=0;
        for(var pos:targets){
            var before=w.getBlockState(pos);
            if(wire(before)){if(Foam.Covered.apply(w,pos))made++;continue;}
            if(before.getBlock() instanceof Scaffold frame&&frame.iron)continue;
            if(w.setBlockAndUpdate(pos,Terrain.block("foam"))){
                if(scaffold)Block.dropResources(before,w,pos);
                made++;
            }
        }
        return made;
    }
}
