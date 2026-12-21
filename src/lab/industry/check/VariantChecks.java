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

import net.neoforged.neoforge.transfer.item.ItemResource;

final class VariantChecks {
    static boolean accepts(ItemStack filter,ItemStack tested,int meta,int nbt){
        var s=stack("advanced_pulling_upgrade");
        Upgrade.patterns(s,List.of(filter));
        update(s,t->{t.putInt("meta",meta);t.putInt("nbt",nbt);});
        return Upgrade.predicate(s).test(ItemResource.of(tested));
    }
    private static ItemStack crystal(int eu){var item=stack("energy_crystal");Charge.set(item,eu);return item;}
    static void options(GameTestHelper h){
        var p=h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var hand=net.minecraft.world.InteractionHand.OFF_HAND;
        var held=stack("advanced_pulling_upgrade");
        Upgrade.patterns(held,List.of(crystal(120000)));p.setItemInHand(hand,held);
        var ui=(Handheld)Handheld.provider(Handheld.Device.FILTER,p,hand,null).createMenu(4,p.getInventory(),p);
        p.containerMenu=ui;
        var limits=new Upgrade.Setting(3,65536,0,200000,1);
        h.assertTrue(new Handheld.Filter(4,1,limits).apply(p),"valid off-hand update");
        h.assertTrue(!new Handheld.Filter(4,1,new Upgrade.Setting(3,-1,0,1,1)).apply(p)
             &&!new Handheld.Filter(4,1,new Upgrade.Setting(3,4,0,1,4)).apply(p)
             &&!new Handheld.Filter(5,1,limits).apply(p)&&!new Handheld.Filter(4,2,limits).apply(p),"range and menu validation");
        var test=Upgrade.predicate(held);
        for(int n:new int[]{0,65535,65536,65537,120000,199999,200000,300000})
            h.assertTrue(test.test(ItemResource.of(crystal(n)))==(n>=65536&&n<200000),"charge "+n);
        for(int op=0;op<4;op++){
            h.assertTrue(new Handheld.Filter(4,1,new Upgrade.Setting(2,100000,op,0,0)).apply(p),"op value");
            var gate=Upgrade.predicate(held);
            for(int n:new int[]{99999,100000,100001})h.assertTrue(gate.test(ItemResource.of(crystal(n)))==
                (op==0?n>=100000:op==1?n>100000:op==2?n<100000:n<=100000),"op "+op+" for "+n);
        }
        Upgrade.patterns(held,List.of());
        h.assertTrue(new Handheld.Filter(4,0,new Upgrade.Setting(2,Integer.MAX_VALUE,2,0,1)).apply(p)
            &&new Handheld.Filter(4,1,limits).apply(p)&&Upgrade.predicate(held).test(ItemResource.of(crystal(65536)))
            &&!Upgrade.predicate(held).test(ItemResource.of(stack("iron_plate"))),"both numeric, empty templates");
        p.setItemInHand(hand,stack("advanced_pulling_upgrade"));
        h.assertTrue(!new Handheld.Filter(4,1,limits).apply(p),"changed held item");
        h.succeed();
    }
    static void blocks(GameTestHelper h){
        var white=of("minecraft:white_wool");var red=of("minecraft:red_wool");
        h.assertTrue(Upgrade.meta(red)==14&&Upgrade.meta(of("minecraft:black_banner"))==0&&Upgrade.meta(of("minecraft:white_banner"))==15,"vanilla color order");
        h.assertTrue(accepts(white,red,0,0)&&!accepts(white,red,1,0)&&accepts(white,red,0,1)&&accepts(white,red,0,2),"vanilla metadata independent of tags");
        h.assertTrue(!accepts(white,of("minecraft:white_bed"),0,0)&&accepts(of("minecraft:coal"),of("minecraft:charcoal"),0,0)
            &&!accepts(of("minecraft:birch_log"),of("minecraft:acacia_log"),0,0)&&accepts(of("minecraft:birch_log"),of("minecraft:jungle_log"),0,0),"old vanilla families");
        h.assertTrue(Upgrade.meta(stack("red_wall"))==13&&Upgrade.meta(stack("red_painter"))==14&&Upgrade.meta(stack("rubber_sheet"))==1
            &&Upgrade.meta(stack("reinforced_wood_scaffold"))==1&&Upgrade.meta(stack("carbon_boat"))==2&&Upgrade.meta(stack("chilling_tfbp"))==1,"original ordinal values");
        var copper=of("minecraft:copper_ingot");
        h.assertTrue(Upgrade.meta(copper)==2&&accepts(stack("tin_ingot"),copper,0,1)&&!accepts(stack("tin_ingot"),copper,1,0)
            &&!accepts(stack("tin_ingot"),of("minecraft:iron_ingot"),0,0)&&Upgrade.meta(of("minecraft:copper_block"))==6,"vanilla copper");
        h.assertTrue(accepts(stack("copper_cable"),stack("bare_copper_cable"),1,0)&&!accepts(stack("copper_cable"),stack("bare_copper_cable"),0,1)
            &&!accepts(stack("copper_cable"),stack("tin_cable"),1,0),"cable type versus insulation");
        h.assertTrue(accepts(stack("bronze_pipe_tiny"),stack("bronze_pipe_large"),1,0)&&!accepts(stack("bronze_pipe_tiny"),stack("bronze_pipe_large"),0,2),"pipe type versus size");
        h.succeed();
    }
}
