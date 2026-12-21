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

import net.minecraft.world.item.crafting.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.neoforged.neoforge.network.connection.ConnectionType;
import io.netty.buffer.Unpooled;

final class DictionaryChecks {
    static void aliases(GameTestHelper h){
        var level=h.getLevel();var press=new Processing();
        var tin=of("factorychecks:foreign_tin");
        h.assertTrue(IngredientNames.resolve("OreDict:ingotTin").stream().anyMatch(s->s.is(tin.getItem())),"foreign ingot in command");
        h.assertTrue(IngredientNames.resolve("OreDict:itemInsulatedGoldCable").getFirst().is(ic("gold_cable_2x")),"unused alias from OreDictionaryEntries");
        h.assertTrue(Mining.value(BuiltInRegistries.BLOCK.getOptional(Identifier.parse("minecraft:magenta_concrete")).orElseThrow().defaultBlockState())==5,"diamond value by block tag");
        h.assertTrue(Mining.value(Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState())==5,"native value");
        var plate=Craft.craft(level,2,1,List.of(tin,stack("forge_hammer")),null);
        h.assertTrue(plate!=null&&plate.result().is(ic("tin_plate"))&&plate.remainder().get(1).getDamageValue()==1,"tagged ingot plus hammer");
        var result=press.lookup(level,"compressor",tin.copyWithCount(9));
        h.assertTrue(result!=null&&result.cost()==9&&result.product().is(ic("tin_block")),"tag in compression");
        h.assertTrue(press.lookup(level,"compressor",tin.copyWithCount(8))==null,"preserve amount");
        var powder=press.lookup(level,"macerator",of("factorychecks:cassiterite"));
        h.assertTrue(powder!=null&&powder.product().is(ic("crushed_tin"))&&powder.product().getCount()==2,"external replacement ore");
        var cutter=press.lookup(level,"block_cutter",stack("rubber_wood"));
        h.assertTrue(cutter!=null&&cutter.product().is(Items.JUNGLE_PLANKS)&&cutter.product().getCount()==4,"specific dictionary rule before logs");
        h.succeed();
    }
    static void recipes(GameTestHelper h){
        boolean strict=IndustrialChecks.class.getResource("/factorychecks-fluids.tsv")!=null;
        var level=h.getLevel();
        var tin=of("factorychecks:foreign_tin");
        if(strict){
            h.assertTrue(!Balance.recyclable(id(tin))&&!Balance.recyclable("ic2:tin_ingot")&&!Balance.recyclable("minecraft:pumpkin")
                &&!Balance.recyclable("ic2:advanced_circuit")&&!Balance.recyclable("minecraft:jungle_log")&&Balance.recyclable("ic2:lead_ingot"),"recycler dictionary, tag, group and wildcard");
            h.assertTrue(Mining.value(Blocks.DIORITE.defaultBlockState())==1&&Mining.value(Blocks.CALCITE.defaultBlockState())==1&&
                Mining.value(Blocks.ACACIA_PLANKS.defaultBlockState())==1&&Mining.value(Blocks.STONE.defaultBlockState())==0,"metadata, tag and dictionary scanner rules");
            h.assertTrue(level.recipeAccess().recipeMap().values().stream().anyMatch(r->r.id().identifier().toString().equals("ic2:craft/circuit")),"purge leaves own crafting intact");
        }
        var recipeManager=level.recipeAccess();
        var input=new SingleRecipeInput(of("factorychecks:fresh_alloy"));
        for(var cook:List.of(recipeManager.getRecipeFor(RecipeType.SMELTING,input,level).orElseThrow().value(),
                recipeManager.getRecipeFor(RecipeType.BLASTING,input,level).orElseThrow().value())){
            var out=cook.assemble(input);
            h.assertTrue(out.is(strict?ic("tin_ingot"):tin.getItem())&&out.getCount()==3&&cook.cookingTime()==84&&cook.experience()==.75f
                &&cook.group().equals("metal_test"),"preference and retained cooking data "+out);
        }
        h.assertTrue(new Processing().lookup(level,"electric_furnace",input.item()).product().is(strict?ic("tin_ingot"):tin.getItem()),"industrial furnace");
        FurnaceExperienceChecks.foreign(h,input.item());
        for(boolean advanced:List.of(false,true)){
            String path=advanced?"energy_pack":"macerator";
            var recipe=recipeManager.recipeMap().values().stream().filter(r->r.id().identifier().toString().equals("ic2:craft/"+path)).findFirst().orElseThrow();
            for(boolean foreign:List.of(false,true)){
                var board=foreign?of("factorychecks:"+(advanced?"logic_board":"control_board")):stack(advanced?"advanced_circuit":"circuit");
                var f=new ItemStack(Items.FLINT);var stone=new ItemStack(Items.COBBLESTONE);
                var l=stack("iron_casing");var b=stack("energy_crystal");
                var grid=advanced?List.of(board,l,board,b,l,b,l,ItemStack.EMPTY,l):List.of(f,f,f,stone,stack("machine_casing"),stone,ItemStack.EMPTY,board,ItemStack.EMPTY);
                var crafted=Craft.craft(level,3,3,grid,null);
                boolean allowed=!strict||!foreign;
                h.assertTrue(allowed?crafted!=null&&crafted.result().is(ic(path)):crafted==null,"circuit "+path+" foreign="+foreign+" strict="+strict);
                var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),level.registryAccess(),ConnectionType.NEOFORGE);
                try{
                    RecipeHolder.STREAM_CODEC.encode(buf,recipe);
                    var copy=(CraftingRecipe)RecipeHolder.STREAM_CODEC.decode(buf).value();
                    h.assertTrue(copy.matches(CraftingInput.of(3,3,grid),level)==allowed,"circuit decision replicated "+path);
                }finally{buf.release();}
            }
        }
        h.succeed();
    }
}
