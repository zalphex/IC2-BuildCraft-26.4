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

import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/** Harvest with an actual diamond tool and collect the drops created by this block change. */
public final class Works {
    public static long cost(ServerLevel w,BlockPos p){
        float hardness=w.getBlockState(p).getDestroySpeed(w,p);
        return (long)Math.floor((float)(16*Station.MJ)*((hardness+1F)*2F)*Settings.miningMultiplier.get());
    }
    public static boolean canMine(ServerLevel w,BlockPos p){
        if(!w.isLoaded(p)||!w.getWorldBorder().isWithinBounds(p))return false;
        var s=w.getBlockState(p);
        if(s.isAir()||s.getDestroySpeed(w,p)<0||s.is(block("mining_tube")))return false;
        if(w.getBlockEntity(p) instanceof Trade t&&!t.canRemove(FakePlayerFactory.getMinecraft(w)))return false;
        return s.getDestroyProgress(FakePlayerFactory.getMinecraft(w),w,p)>0;
    }
    public static List<ItemStack> harvest(ServerLevel w,BlockPos p,boolean collectExisting){
        var s=w.getBlockState(p);
        if(!canMine(w,p)||!Mining.permitted(w,p,s))return null;
        var range=new AABB(p).inflate(1);
        Set<ItemEntity> before=collectExisting?Set.of():new HashSet<>(w.getEntitiesOfClass(ItemEntity.class,range));
        var stacks=new ArrayList<>(Mining.drops(w,p,s,Mining.tool(w,false,0)));
        if(!w.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState()))return null;
        for(var e:w.getEntitiesOfClass(ItemEntity.class,range,e->e.isAlive()&&!before.contains(e))){
            stacks.add(e.getItem().copy());e.discard();
        }
        return stacks;
    }
    public static void give(ServerLevel w,BlockPos from,ItemStack item,Direction ignore){
        if(item.isEmpty())return;
        var sides=Direction.values();
        for(int i=sides.length-1;i>0;i--){
            int j=w.getRandom().nextInt(i+1);var side=sides[i];sides[i]=sides[j];sides[j]=side;
        }
        for(int pass=0;pass<2;pass++)for(var d:sides){
            if(ignore==d)continue;
            var target=from.relative(d);if(!w.isLoaded(target))continue;
            if((w.getBlockEntity(target) instanceof Duct)!=(pass==0))continue;
            var output=Transport.items(w,target,d.getOpposite());
            int n=Transport.insert(output,item,item.getCount(),false);
            if(n>0)item.shrink(n);
            if(item.isEmpty())return;
        }
        Block.popResource(w,from,item);
    }
    private Works(){}
}
