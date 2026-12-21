package industry.check;

import industry.ic2.*;
import industry.buildcraft.*;
import static industry.ic2.Stacks.*;
import static industry.check.FactoryChecks.*;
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


import static industry.buildcraft.Station.MJ;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.util.ProblemReporter;

final class PlantRecipeChecks {
    static void recipes(GameTestHelper h){
        var world=h.getLevel();var map=world.recipeAccess().recipeMap();
        var catalog=Refinery.of(map);
        int n=0,bytes=0;
        for(var holder:map.values())if(holder.value() instanceof LaserRecipe||holder.value() instanceof Refinery.Liquid){
            n++;bytes+=RecipeWireChecks.check(h,holder);
        }
        h.assertTrue(n==144&&catalog.fuels.size()==9&&catalog.distilling.size()==10&&catalog.cooling.size()==21&&catalog.heating.size()==21,
            "BC production rows "+n);
        for(var a:BuildCraft.rows("fuels")){
            var f=catalog.fuels.get(a[0]);
            h.assertTrue(f!=null&&f.power()==Long.parseLong(a[1])*MJ&&f.ticks()==Integer.parseInt(a[2])&&
                f.residue()==Integer.parseInt(a[3])&&(f.residue()==0||f.waste().equals("buildcraft:oil_residue")),"fuel "+a[0]);
        }
        for(var a:BuildCraft.rows("distill")){
            var f=catalog.distilling.get(a[0]);
            h.assertTrue(f!=null&&f.amount()==Integer.parseInt(a[1])&&f.gas().equals(a[2])&&f.upper()==Integer.parseInt(a[3])
                &&f.liquid().equals(a[4])&&f.lower()==Integer.parseInt(a[5])&&f.cost()==Long.parseLong(a[6]),"distill "+a[0]);
        }
        var context=SlotDisplayContext.fromLevel(world);
        for(var a:BuildCraft.rows("assembly")){
            var r=AssemblyTable.recipes(map).stream().filter(e->Stacks.id(e.result()).equals(a[0])).findFirst().orElseThrow();
            h.assertTrue(r.result().getCount()==Integer.parseInt(a[1])&&r.cost()==Long.parseLong(a[2])*MJ&&r.ingredients().size()==a.length-3,"materials "+a[0]);
            for(int i=3;i<a.length;i++){
                var material=r.ingredients().get(i-3);
                String[] parts=a[i].split("\\*");
                int cost=parts.length==1?1:Integer.parseInt(parts[0]);
                var samples=material.ingredient().display().resolveForStacks(context);
                h.assertTrue(material.count()==cost&&!samples.isEmpty()&&samples.stream().allMatch(s->Stacks.matches(s,parts[parts.length-1])),
                    "assembly input "+a[0]+" "+a[i]);
            }
        }
        for(var a:BuildCraft.rows("oil")){
            int stage=Integer.parseInt(a[2]);
            String id="buildcraft:"+a[0],root="buildcraft:"+a[1];
            for(int change:new int[]{-1,1}){
                int dest=stage+change;
                var entry=(change>0?catalog.heating:catalog.cooling).get(id);
                if(dest<0||dest>2)h.assertTrue(entry==null,"no oil step "+id+" "+change);
                else h.assertTrue(entry!=null&&entry.amount()==10&&entry.before()==stage&&entry.after()==dest&&
                    entry.out().equals(root+(dest==0?"":"_heat_"+dest)),"oil step "+id+" "+change);
            }
        }
        System.out.println("BC_PRODUCTION_SYNC "+n+" recipes, "+bytes+" bytes");
        h.succeed();
    }
    static void compatibility(GameTestHelper h){
        var t=SiliconChecks.table(h,4,4);
        var registry=h.getLevel().registryAccess();
        var output=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,registry);
        output.putString("ActiveRecipe","buildcraft:redstone_chipset");
        var old=output.list("Saved",ItemStack.CODEC);old.add(bs("redstone_chipset"));old.add(bs("iron_chipset"));
        t.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,registry,output.buildResult()));
        t.setItem(0,new ItemStack(Items.REDSTONE,2));t.setItem(1,new ItemStack(Items.IRON_INGOT));t.refresh();
        h.assertTrue(t.needed()==10000*MJ&&t.task().result().is(BuildCraft.item("redstone_chipset")),"active key 0.2 legacy");
        var nbt=t.saveCustomOnly(registry);
        t.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,registry,nbt));t.refresh();
        h.assertTrue(t.needed()==10000*MJ&&t.choices().size()==2,"saved both");
        t.receiveLaser(10000*MJ);
        h.runAfterDelay(3,()->{
            h.assertTrue(t.needed()==20000*MJ&&t.task().result().is(BuildCraft.item("iron_chipset")),"rotated second entry");
            h.succeed();
        });
    }
}
