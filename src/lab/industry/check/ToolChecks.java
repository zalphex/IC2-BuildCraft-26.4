package industry.check;

import industry.ic2.*;
import static industry.ic2.Stacks.*;
import static industry.ic2.IndustrialMachine.*;
import static industry.check.IndustrialChecks.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import net.minecraft.world.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.*;

final class ToolChecks {
    static InteractionResult hit(Player p,BlockPos pos,Direction face){
        var s=p.getMainHandItem();
        var hit=new BlockHitResult(Vec3.atCenterOf(pos).relative(face,.5),face,pos,false);
        return s.getItem().onItemUseFirst(s,new UseOnContext(p,InteractionHand.MAIN_HAND,hit));
    }
    static void wrench(GameTestHelper h){
        var user=h.makeMockPlayer(GameType.SURVIVAL);
        var m=put(h,4,1,3,"macerator",Direction.NORTH);
        user.setItemInHand(InteractionHand.MAIN_HAND,stack("electric_wrench"));charge(user.getMainHandItem(),1100);
        var pos=m.getBlockPos();
        hit(user,pos,Direction.WEST);
        h.assertTrue(m.facing()==Direction.WEST&&stored(user.getMainHandItem())==1000,"rotate 100 EU");
        m.setItem(INPUT,stack("minecraft:cobblestone",7));
        hit(user,pos,Direction.WEST);
        h.assertTrue(h.getLevel().getBlockState(pos).isAir()&&stored(user.getMainHandItem())==0,"dismantle 1000 EU");
        var drops=h.getLevel().getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(1.0));
        h.assertTrue(drops.stream().anyMatch(x->x.getItem().is(ic("macerator"))),"drop complete machine");
        h.assertTrue(drops.stream().mapToInt(e->e.getItem().is(Items.COBBLESTONE)?e.getItem().getCount():0).sum()==7,"drop inventory once");
        h.succeed();
    }
    static void harvest(GameTestHelper h){
        var p=h.makeMockPlayer(GameType.SURVIVAL);var w=h.getLevel();var m=put(h,3,1,4,"macerator");
        var regular=Block.getDrops(m.getBlockState(),w,m.getBlockPos(),m,p,new ItemStack(Items.DIAMOND_PICKAXE));
        var correct=Block.getDrops(m.getBlockState(),w,m.getBlockPos(),m,p,stack("wrench_new"));
        h.assertTrue(regular.size()==1&&regular.getFirst().is(ic("machine_casing"))&&correct.size()==1&&correct.getFirst().is(ic("macerator")),"harvest tool controls drop");
        var b=put(h,3,1,6,"batbox");b.putEnergy(30000);
        var cell=Block.getDrops(b.getBlockState(),w,b.getBlockPos(),b,p,stack("wrench_new")).getFirst();
        var other=put(h,6,2,4,"batbox");other.placed(p,cell);
        h.assertTrue(other.energy()==24000,"80% storage retention");
        h.succeed();
    }
    static void move(GameTestHelper h){
        var p=h.makeMockPlayer(GameType.SURVIVAL);var w=h.getLevel();
        var b=put(h,3,1,4,"iridium_storage_box");b.setItem(125,stack("minecraft:diamond",39));
        var pos=b.getBlockPos();w.destroyBlock(pos,true);
        var drops=w.getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(1));
        h.assertTrue(drops.size()==1&&drops.getFirst().getItem().is(ic("iridium_storage_box")),"packed contents no duplication "+drops);
        var other=put(h,5,1,4,"iridium_storage_box");other.placed(p,drops.getFirst().getItem());
        expect(h,other,125,"minecraft:diamond",39);
        var t=put(h,5,1,6,"steel_tank");t.tank(0).fill("ic2:coolant",112550,true);
        var packed=Block.getDrops(t.getBlockState(),w,t.getBlockPos(),t,p,stack("wrench_new")).getFirst();
        var fresh=put(h,3,1,3,"steel_tank");fresh.placed(p,packed);
        h.assertTrue(fresh.tank(0).available("ic2:coolant")==112550,"portable tank");
        h.succeed();
    }
    static void painter(GameTestHelper h){
        var p=h.makeMockPlayer(GameType.SURVIVAL);var w=h.getLevel();var pos=h.absolutePos(new BlockPos(4,1,5));
        w.setBlockAndUpdate(pos,Blocks.GLASS.defaultBlockState());
        var brush=stack("light_blue_painter");brush.setDamageValue(31);
        p.setItemInHand(InteractionHand.MAIN_HAND,brush);
        hit(p,pos,Direction.WEST);
        h.assertTrue(w.getBlockState(pos).is(((BlockItem)item("minecraft:light_blue_stained_glass")).getBlock())&&p.getMainHandItem().is(ic("painter")),"painter and empty tool");
        put(h,4,1,5,"orange_wall");
        var next=stack("red_painter");next.setDamageValue(31);update(next,t->t.putBoolean("autoRefill",true));
        p.setItemInHand(InteractionHand.MAIN_HAND,next);p.getInventory().setItem(4,stack("minecraft:red_dye",2));
        hit(p,pos,Direction.DOWN);
        h.assertTrue(w.getBlockState(pos).is(((BlockItem)ic("red_wall")).getBlock())&&next.getDamageValue()==0&&p.getInventory().getItem(4).getCount()==1,"dye auto refill");
        h.succeed();
    }
}
