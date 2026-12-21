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
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.phys.*;

final class InteractionChecks {
    private static boolean use(Player p,BlockPos pos,Direction face){
        var hit=new BlockHitResult(Vec3.atCenterOf(pos).relative(face,.5),face,pos,false);
        return p.getMainHandItem().useOn(new UseOnContext(p,InteractionHand.MAIN_HAND,hit)).consumesAction();
    }
    static void materials(GameTestHelper h){
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        var hand=InteractionHand.MAIN_HAND;
        var level=h.getLevel();var point=new BlockPos(3,1,3);
        var pos=h.absolutePos(point);
        p.setPos(pos.getX(),pos.getY(),pos.getZ()+2);
        h.setBlock(point,Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING,Direction.EAST));
        p.setItemInHand(hand,stack("resin",2));
        h.assertTrue(!use(p,pos,Direction.WEST),"back is not sticky");
        h.assertTrue(use(p,pos,Direction.EAST)&&level.getBlockState(pos).is(Blocks.STICKY_PISTON)
            &&level.getBlockState(pos).getValue(BlockStateProperties.FACING)==Direction.EAST&&p.getMainHandItem().getCount()==1,"resin sticks to piston head");
        h.setBlock(point,Blocks.STONE);
        h.assertTrue(use(p,pos,Direction.UP)&&p.getMainHandItem().isEmpty()&&level.getBlockState(pos.above()).getBlock().asItem()==ic("resin_sheet"),"place sticky mat");
        p.setItemInHand(hand,stack("water_sheet"));
        h.assertTrue(use(p,pos,Direction.WEST)&&level.getBlockState(pos.west()).is(Blocks.WATER)&&p.getMainHandItem().isEmpty(),"water sheet");
        p.setItemInHand(hand,stack("cf_powder"));
        h.assertTrue(use(p,pos.west(),Direction.UP)&&level.getFluidState(pos.west()).is(BuiltInRegistries.FLUID
            .getOptional(Identifier.parse("ic2:construction_foam")).orElseThrow())&&p.getMainHandItem().isEmpty(),"foam powder and water");
        p.setItemInHand(hand,stack("lava_sheet"));
        h.assertTrue(use(p,pos,Direction.EAST)&&level.getBlockState(pos.east()).is(Blocks.LAVA),"lava sheet");
        h.assertTrue(stack("quantum_helmet").getRarity()==Rarity.RARE&&stack("advanced_circuit").getRarity()==Rarity.UNCOMMON&&
            stack("iridium_storage_box").getRarity()==Rarity.EPIC,"rarities");
        h.succeed();
    }
    static void wrap(GameTestHelper h){
        var p=h.makeMockPlayer(GameType.SURVIVAL);var w=h.getLevel();
        var pos=h.absolutePos(new BlockPos(3,2,4));
        p.setPos(pos.getX(),pos.getY(),pos.getZ()+2);
        var cutter=stack("cutter");
        p.setItemInHand(InteractionHand.MAIN_HAND,cutter);
        put(h,3,2,4,"bare_gold_cable");
        h.assertTrue(!use(p,pos,Direction.UP)&&cutter.getDamageValue()==0,"rubber required");
        p.getInventory().setItem(11,stack("rubber",4));
        h.assertTrue(use(p,pos,Direction.UP)&&use(p,pos,Direction.UP)&&!use(p,pos,Direction.UP)
            &&cutter.getDamageValue()==2&&p.getInventory().getItem(11).getCount()==2,"two layers");
        var wire=w.getBlockState(pos);
        h.assertTrue(wire.getBlock().asItem()==ic("gold_cable_2x"),"gold cable upgraded");
        wire.attack(w,pos,p);
        h.assertTrue(w.getBlockState(pos).getBlock().asItem()==ic("gold_cable")&&cutter.getDamageValue()==5,"remove one layer by attack");
        h.assertTrue(Foam.Covered.apply(w,pos),"enclose cable");
        var outer=w.getBlockState(pos).getBlock();
        h.assertTrue(use(p,pos,Direction.UP)&&w.getBlockState(pos).getBlock()==outer&&
            Foam.Covered.wire(w.getBlockState(pos)).getBlock().asItem()==ic("gold_cable_2x"),"insulation behind foam");
        p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);p.setItemInHand(InteractionHand.OFF_HAND,cutter);
        w.getBlockState(pos).attack(w,pos,p);
        h.assertTrue(cutter.getDamageValue()==9&&Foam.Covered.wire(w.getBlockState(pos)).getBlock().asItem()==ic("gold_cable"),"offhand cutters");
        int dropped=w.getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(1)).stream()
            .map(ItemEntity::getItem).filter(s->s.is(ic("rubber"))).mapToInt(ItemStack::getCount).sum();
        h.assertTrue(dropped==2,"return one rubber per removed layer");h.succeed();
    }
    private static DispenserBlockEntity dispense(GameTestHelper h,int z,String id){
        var pos=new BlockPos(2,2,z);
        h.setBlock(pos,Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING,Direction.EAST));
        var dispenser=h.getBlockEntity(pos,DispenserBlockEntity.class);
        dispenser.setItem(2,stack(id,3));
        h.setBlock(pos.west(),Blocks.REDSTONE_BLOCK);
        return dispenser;
    }
    static void dispenser(GameTestHelper h){
        var w=h.getLevel();
        var boxes=dispense(h,2,"scrap_box");
        var tnt=dispense(h,5,"itnt");
        var blocked=dispense(h,8,"itnt");
        h.setBlock(3,2,8,Blocks.BEDROCK);
        h.runAfterDelay(7,()->{
            var output=w.getEntitiesOfClass(ItemEntity.class,new AABB(boxes.getBlockPos().east()).inflate(2));
            h.assertTrue(boxes.getItem(2).getCount()==2&&output.size()==1&&!output.getFirst().getItem().is(ic("scrap_box")),"dispenser opens one box");
            var primed=w.getEntitiesOfClass(Explosives.ChargeEntity.class,new AABB(tnt.getBlockPos().east()).inflate(2));
            h.assertTrue(tnt.getItem(2).getCount()==2&&primed.size()==1&&primed.getFirst().getFuse()>52,"primed industrial TNT");
            primed.getFirst().discard();
            h.assertTrue(blocked.getItem(2).getCount()==3&&w.getBlockState(blocked.getBlockPos().east()).is(Blocks.BEDROCK),"protected outlet");
            h.succeed();
        });
    }
}
