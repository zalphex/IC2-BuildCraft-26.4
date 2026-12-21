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
final class OreChecks {
    static void copper(GameTestHelper h){
        var world=h.getLevel();var lookup=new Processing();
        for(String name:List.of("copper_ore","copper_ingot","copper_block","deepslate_copper_ore","raw_copper","copper_nugget")){
            var id=Identifier.parse("ic2:"+name);
            h.assertTrue(BuiltInRegistries.BLOCK.getOptional(id).isEmpty()&&BuiltInRegistries.ITEM.getOptional(id).isEmpty(),"duplicate "+id);
        }
        for(Item item:List.of(Items.COPPER_ORE,Items.DEEPSLATE_COPPER_ORE,Items.RAW_COPPER)){
            var res=lookup.lookup(world,"macerator",new ItemStack(item));
            h.assertTrue(res!=null&&res.product().is(ic("crushed_copper"))&&res.product().getCount()==2,"crush "+item);
            h.assertTrue(lookup.lookup(world,"electric_furnace",new ItemStack(item)).product().is(Items.COPPER_INGOT),"smelt ore "+item);
        }
        for(String name:List.of("copper_dust","crushed_copper","purified_copper")){
            var res=lookup.lookup(world,"electric_furnace",stack(name));
            h.assertTrue(res!=null&&res.product().is(Items.COPPER_INGOT),"smelt product "+name);
        }
        var ingot=new ItemStack(Items.COPPER_INGOT);
        var wire=lookup.lookup(world,"metal_former_extruding",ingot);
        h.assertTrue(wire!=null&&wire.product().is(ic("bare_copper_cable"))&&wire.product().getCount()==3,"wire");
        var plate=lookup.lookup(world,"metal_former_rolling",ingot);
        h.assertTrue(plate.product().is(ic("copper_plate")),"rolling");
        var block=lookup.lookup(world,"compressor",ingot.copyWithCount(9));
        h.assertTrue(block.cost()==9&&block.product().is(item("minecraft:copper_block")),"compressor");
        var cut=lookup.lookup(world,"block_cutter",block.product());
        h.assertTrue(cut.product().is(ic("copper_plate"))&&cut.product().getCount()==9,"cutter");
        var hammer=Craft.craft(world,2,1,List.of(ingot,stack("forge_hammer")),null);
        h.assertTrue(hammer!=null&&hammer.result().is(ic("copper_plate"))&&hammer.remainder().get(1).getDamageValue()==1,"hand-hammered plate");
        var bundle=Craft.craft(world,3,3,Collections.nCopies(9,ingot),null);
        var unpack=Craft.craft(world,1,1,List.of(bundle.result()),null);
        h.assertTrue(bundle.result().is(item("minecraft:copper_block"))&&unpack.result().is(Items.COPPER_INGOT)&&unpack.result().getCount()==9,"vanilla block round trip");
        var c=put(h,3,1,3,"macerator");c.setItem(INPUT,new ItemStack(Items.RAW_COPPER));c.putEnergy(600);
        var f=put(h,6,1,3,"electric_furnace");f.setItem(INPUT,stack("copper_dust"));f.putEnergy(600);
        h.runAfterDelay(305,()->{
            expect(h,c,OUT,"ic2:crushed_copper",2);
            expect(h,f,OUT,"minecraft:copper_ingot",1);
            h.succeed();
        });
    }
    static void rock(GameTestHelper h){
        var world=h.getLevel();var lookup=new Processing();int x=1;
        for(var metal:List.of("tin","lead","uranium","iridium"))for(boolean deep:List.of(false,true)){
            boolean rare=metal.equals("iridium");
            String name=deep?"deepslate_"+metal+"_ore":rare?"iridium_ore_block":metal+"_ore";
            var state=BuiltInRegistries.BLOCK.getOptional(Identifier.parse("ic2:"+name)).orElseThrow().defaultBlockState();
            var pos=new BlockPos(x++,2,4);
            h.setBlock(pos,state);
            var pick=Mining.tool(world,false,3);
            h.assertTrue(Mining.value(state)>0&&pick.isCorrectToolForDrops(state),"miner/diamond tool "+name);
            if(rare)h.assertTrue(!new ItemStack(Items.IRON_PICKAXE).isCorrectToolForDrops(state),"too soft "+name);
            var silk=Mining.drops(world,h.absolutePos(pos),state,Mining.tool(world,true,0));
            h.assertTrue(silk.size()==1&&silk.getFirst().is(ic(name)),"silk touch "+name);
            var normal=Mining.drops(world,h.absolutePos(pos),state,pick);
            h.assertTrue(normal.size()==1&&normal.getFirst().getCount()==1&&normal.getFirst().is(ic(rare?"iridium_ore":name)),"ore yield "+name);
            var res=lookup.lookup(world,"macerator",stack(name));
            h.assertTrue(res!=null&&res.product().is(ic(rare?"iridium_ore":"crushed_"+metal))&&res.product().getCount()==(rare?1:2),"mill "+name);
            if(!rare&&!metal.equals("uranium"))
                h.assertTrue(lookup.lookup(world,"iron_furnace",stack(name)).product().is(ic(metal+"_ingot")),"smelt "+name);
        }
        h.succeed();
    }
}
