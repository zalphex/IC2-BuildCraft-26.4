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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.*;

final class PowerToolChecks {
    private static ItemStack equip(Player p,String name,int charge){
        var s=stack(name);Charge.set(s,charge);p.setItemInHand(InteractionHand.MAIN_HAND,s);
        return s;
    }
    static void drills(GameTestHelper h){
        var w=h.getLevel();var p=h.makeMockPlayer(GameType.SURVIVAL);
        var pos=h.absolutePos(new BlockPos(4,2,4));w.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        var drill=equip(p,"drill",50);
        var stone=w.getBlockState(pos);
        h.assertTrue(drill.isCorrectToolForDrops(stone)&&drill.getDestroySpeed(stone)==8&&!drill.isCorrectToolForDrops(Blocks.OBSIDIAN.defaultBlockState()),"iron tools");
        drill.mineBlock(w,stone,pos,p);
        h.assertTrue(Charge.get(drill)==0&&drill.getDestroySpeed(stone)==1&&!drill.isCorrectToolForDrops(stone),"empty drill");
        drill=equip(p,"diamond_drill",200);
        h.assertTrue(drill.getDestroySpeed(stone)==16&&drill.isCorrectToolForDrops(Blocks.OBSIDIAN.defaultBlockState()),"diamond");
        drill.mineBlock(w,stone,pos,p);h.assertTrue(Charge.get(drill)==120,"diamond cost");
        drill=equip(p,"iridium_drill",900);
        PowerTools.iridium(w,drill,true);
        var ench=w.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        h.assertTrue(drill.getTagEnchantments().getLevel(ench.getOrThrow(Enchantments.FORTUNE))==3&&
            drill.getTagEnchantments().getLevel(ench.getOrThrow(Enchantments.SILK_TOUCH))==1&&drill.getDestroySpeed(stone)==24,"fortune silk");
        var drops=Block.getDrops(stone,w,pos,null,p,drill);
        h.assertTrue(drops.size()==1&&drops.getFirst().is(Items.STONE),"silk touch drops "+drops);
        PowerTools.iridium(w,drill,false);drill.mineBlock(w,stone,pos,p);
        h.assertTrue(Charge.get(drill)==100&&drill.getTagEnchantments().getLevel(ench.getOrThrow(Enchantments.SILK_TOUCH))==0,"iridium");
        h.succeed();
    }
    static void blade(GameTestHelper h){
        var w=h.getLevel();var p=h.makeMockPlayer(GameType.SURVIVAL);
        var tool=equip(p,"nano_saber",6000);
        tool.getItem().use(w,p,InteractionHand.MAIN_HAND);
        h.assertTrue(PowerTools.active(tool)&&Charge.get(tool)==6000&&tool.getDestroySpeed(Blocks.COBWEB.defaultBlockState())==50,"active saber");
        var victim=h.makeMockPlayer(GameType.SURVIVAL);var helmet=stack("nano_helmet");var boots=stack("nano_boots");
        Charge.set(helmet,80000);Charge.set(boots,7000);
        victim.setItemSlot(EquipmentSlot.HEAD,helmet);victim.setItemSlot(EquipmentSlot.FEET,boots);
        tool.postHurtEnemy(victim,p);
        h.assertTrue(Charge.get(helmet)==32000&&victim.getItemBySlot(EquipmentSlot.FEET).isEmpty()&&Charge.get(tool)==1600,"armor "+Charge.get(helmet)+" "+Charge.get(tool));
        tool.getItem().use(w,p,InteractionHand.MAIN_HAND);
        tool.postHurtEnemy(victim,p);h.assertTrue(!PowerTools.active(tool)&&Charge.get(tool)==1600,"inactive saber");
        h.succeed();
    }
    static void shears(GameTestHelper h){
        var w=h.getLevel();var p=h.makeMockPlayer(GameType.SURVIVAL);
        var pos=h.absolutePos(new BlockPos(4,2,4));var leaves=Blocks.OAK_LEAVES.defaultBlockState();
        w.setBlockAndUpdate(pos,leaves);
        var saw=equip(p,"chainsaw",1000);
        var drops=Block.getDrops(leaves,w,pos,null,p,saw);
        h.assertTrue(saw.getDestroySpeed(leaves)==12&&drops.size()==1&&drops.getFirst().is(Items.OAK_LEAVES),"shears drops "+drops);
        saw.mineBlock(w,leaves,pos,p);saw.postHurtEnemy(h.makeMockPlayer(GameType.SURVIVAL),p);
        h.assertTrue(Charge.get(saw)==800,"chainsaw energy");
        update(saw,n->n.putBoolean("disableShear",true));
        h.assertTrue(Block.getDrops(leaves,w,pos,null,p,saw).stream().noneMatch(s->s.is(Items.OAK_LEAVES)),"shears off");
        h.succeed();
    }
    static void till(GameTestHelper h){
        var w=h.getLevel();var p=h.makeMockPlayer(GameType.SURVIVAL);
        var pos=h.absolutePos(new BlockPos(4,2,4));w.setBlockAndUpdate(pos,Blocks.GRASS_BLOCK.defaultBlockState());
        var hoe=equip(p,"electric_hoe",100);
        var ctx=new UseOnContext(p,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false));
        hoe.getItem().useOn(ctx);
        h.assertTrue(w.getBlockState(pos).is(Blocks.FARMLAND)&&Charge.get(hoe)==50,"farmland");
        hoe.getItem().useOn(ctx);h.assertTrue(Charge.get(hoe)==50,"same block");h.succeed();
    }
}
