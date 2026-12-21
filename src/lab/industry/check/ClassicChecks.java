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
import java.nio.charset.StandardCharsets;

final class ClassicChecks {
    static void layout(GameTestHelper h){
        h.assertTrue(IC2Profile.classic()&&IC2Profile.visible("lappack")&&IC2Profile.visible("uranium_ingot")&&!IC2Profile.visible("thermal_centrifuge"),"Classic visibility");
        h.assertTrue(Processing.rows(h.getLevel().recipeAccess().recipeMap()).size()==54,"Classic processing files and iridium, got "+Processing.rows(h.getLevel().recipeAccess().recipeMap()).size());
        var mfe=put(h,1,1,1,"mfe");var mfsu=put(h,5,1,1,"mfsu");
        h.assertTrue(mfe.energyCapacity()==600000&&mfe.tier()==2&&mfe.outputTier()==2&&mfsu.energyCapacity()==10000000&&mfsu.tier()==3&&mfsu.outputTier()==3,"Classic stores");
        var armor=stack("lappack");Charge.set(armor,20000000);
        h.assertTrue(Charge.get(armor)==20000000&&Charge.spec(armor).tier()==4&&Charge.spec(armor).supply(),"lap pack");
        var furnace=put(h,1,2,6,"electric_furnace");furnace.setItem(INPUT,new ItemStack(Items.IRON_INGOT));furnace.putEnergy(300);
        var compressor=put(h,5,2,6,"compressor");compressor.setItem(INPUT,stack("deepslate_uranium_ore"));compressor.putEnergy(600);
        var mix=Craft.craft(h.getLevel(),2,1,List.of(stack("empty_cell"),new ItemStack(Items.WATER_BUCKET)),null);
        h.assertTrue(mix!=null&&mix.result().is(ic("water_cell"))&&mix.remainder().get(1).is(Items.BUCKET),"water cell with bucket return");
        var tin=Craft.craft(h.getLevel(),3,1,List.of(stack("tin_ingot"),stack("tin_ingot"),stack("tin_ingot")),null);
        h.assertTrue(tin!=null&&tin.result().is(ic("bare_tin_cable"))&&tin.result().getCount()==9,"tin cables in Classic");
        h.runAfterDelay(304,()->{
            expect(h,furnace,OUT,"refined_iron_ingot",1);expect(h,compressor,OUT,"uranium_ingot",1);
            h.succeed();
        });
    }
    static void uu(GameTestHelper h){
        var expect=new HashMap<Integer,ItemStack>();
        try(var stream=Objects.requireNonNull(ClassicChecks.class.getResourceAsStream("/expected-uu.tsv"))){
            for(var row:new String(stream.readAllBytes(),StandardCharsets.UTF_8).lines().toList()){
                var v=row.split("\t");expect.put(Integer.valueOf(v[0]),Stacks.of(v[1],Integer.parseInt(v[2])));
            }
        }catch(java.io.IOException ex){throw new java.io.UncheckedIOException(ex);}
        for(int mask=0;mask<512;mask++){
            var grid=new ArrayList<>(Collections.nCopies(9,ItemStack.EMPTY));
            for(int i=0;i<9;i++)if((mask&(256>>i))!=0)grid.set(i,stack("matter"));
            var craft=Craft.craft(h.getLevel(),3,3,grid,null);
            var expected=expect.getOrDefault(mask,ItemStack.EMPTY);var actual=craft==null?ItemStack.EMPTY:craft.result();
            h.assertTrue(ItemStack.matches(actual,expected),"mask "+Integer.toBinaryString(mask)+" got "+actual+", wanted "+expected);
        }
        h.assertTrue(expect.size()==50&&Craft.craft(h.getLevel(),2,2,List.of(stack("matter"),ItemStack.EMPTY,ItemStack.EMPTY,ItemStack.EMPTY),null)==null,"no 2x2 substitution");
        h.succeed();
    }
}
