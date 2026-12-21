package industry.check;

import industry.ic2.*;
import industry.buildcraft.*;
import static industry.check.FactoryChecks.*;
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

import net.neoforged.neoforge.common.crafting.SizedIngredient;
import static industry.buildcraft.Station.MJ;
import static net.minecraft.core.Direction.*;

final class SiliconChecks {
    static AssemblyTable table(GameTestHelper h,int x,int z){return (AssemblyTable)bc(h,x,2,z,"assembly_table");}
    static int index(AssemblyTable t,String result){
        for(int i=0;i<t.choices().size();i++)if(t.choices().get(i).result().is(BuildCraft.item(result)))return i;
        return -1;
    }
    static void laser(GameTestHelper h){
        var laser=(FactoryLaser)bc(h,2,2,5,"laser",EAST);laser.accept(1024*MJ,false);
        var t=table(h,8,5);var bin=FreightChecks.bin(h,9,5);
        t.setItem(0,new ItemStack(Items.CLOCK));t.refresh();
        h.assertTrue(t.toggle(index(t,"timer"))&&t.target()==500*MJ&&Joules.at(h.getLevel(),t.getBlockPos(),UP)==null,"select timer");
        var from=laser.getBlockPos();
        h.assertTrue(laser.visible(from.east(6).south(5))&&!laser.visible(from.east(6).south(6))&&!laser.visible(from.east(7)),"square cone");
        h.runAfterDelay(12,()->{
            h.assertTrue(t.micro()>=40*MJ&&t.micro()<=52*MJ&&t.micro()+laser.micro()==1024*MJ&&t.getBlockPos().equals(laser.target()),"visible target "+laser.target()+" MJ "+t.micro());
            long before=t.micro();h.setBlock(5,2,5,Blocks.GLASS);
            h.runAfterDelay(10,()->{
                h.assertTrue(t.micro()==before&&laser.target()==null&&laser.rate()==0,"blocked by non-air "+t.micro());
                h.setBlock(5,2,5,Blocks.AIR);
                h.runAfterDelay(126,()->{
                    h.assertTrue(bin.countItem(BuildCraft.item("timer"))==1&&laser.micro()==524*MJ&&t.micro()==0&&t.needed()==0,"500 MJ "+laser.micro()+" "+t.micro()+" "+bin.getItem(0));h.succeed();
                });
            });
        });
    }
    static void low(GameTestHelper h){
        var laser=(FactoryLaser)bc(h,4,3,4,"laser",DOWN);laser.accept(60*MJ,false);
        var t=table(h,4,4);
        t.setItem(0,new ItemStack(Items.REDSTONE,2));t.refresh();t.toggle(index(t,"redstone_chipset"));
        h.runAfterDelay(6,()->{
            long delivered=t.micro();
            h.assertTrue(delivered>=2*MJ&&delivered<4*MJ&&delivered+laser.micro()==60*MJ,"low battery curve "+delivered);
            var copy=(AssemblyTable)restore(h,t);
            h.assertTrue(copy.micro()==delivered,"stored table power");t.setItem(0,ItemStack.EMPTY);t.setChanged();
            h.runAfterDelay(4,()->{
                h.assertTrue(t.target()==0&&t.micro()==0&&t.choices().size()==1&&t.state(0)==AssemblyTable.State.SAVED,"remove materials");
                t.setItem(0,new ItemStack(Items.REDSTONE));t.setChanged();
                h.runAfterDelay(4,()->{h.assertTrue(t.target()==10000*MJ&&t.micro()>0,"recipe resumed");h.succeed();});
            });
        });
    }
    static void assembly(GameTestHelper h){
        var t=table(h,4,4);
        int n=0;
        for(var r:AssemblyTable.recipes(h.getLevel().recipeAccess().recipeMap())){
            t.clearContent();int i=0;
            for(var input:r.ingredients()){
                var sample=input.ingredient().display().resolveForFirstStack(
                    net.minecraft.world.item.crafting.display.SlotDisplayContext.fromLevel(h.getLevel())).copyWithCount(input.count());
                h.assertTrue(!sample.isEmpty(),"no actual material "+input);
                t.setItem(i++,sample);
            }
            t.refresh();
            h.assertTrue(t.choices().stream().anyMatch(x->x.id().equals(r.id()))&&!r.result().isEmpty()&&r.cost()>0,"missing "+r.id());
            n++;
        }
        h.assertTrue(n==83,"recipe count "+n);h.succeed();
    }
    static void cycle(GameTestHelper h){
        var t=table(h,4,4);var box=FreightChecks.bin(h,5,4);
        t.setItem(0,new ItemStack(Items.REDSTONE,4));t.setItem(1,new ItemStack(Items.IRON_INGOT,2));t.refresh();
        h.assertTrue(t.toggle(index(t,"iron_chipset"))&&t.toggle(index(t,"redstone_chipset")),"two selections");
        h.assertTrue(t.receiveLaser(40000*MJ)==20000*MJ,"cost and excess");
        h.runAfterDelay(3,()->{
            h.assertTrue(t.getItem(0).getCount()==3&&t.getItem(1).getCount()==1&&t.needed()==10000*MJ,"rotate first "+t.needed());
            var reg=h.getLevel().registryAccess();
            t.loadCustomOnly(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,reg,t.saveCustomOnly(reg)));
            t.refresh();h.assertTrue(t.needed()==10000*MJ,"restore cursor");
            t.receiveLaser(10000*MJ);
            h.runAfterDelay(3,()->{
                h.assertTrue(t.getItem(0).getCount()==2&&box.countItem(BuildCraft.item("redstone_chipset"))==1
                    &&box.countItem(BuildCraft.item("iron_chipset"))==1&&t.needed()==20000*MJ,"cycle");h.succeed();
            });
        });
    }
    static void structurePipe(GameTestHelper h){
        var t=table(h,4,4);
        t.setItem(0,bs("structure_pipe",3));t.setItem(1,new ItemStack(Items.BRICKS));t.refresh();
        h.assertTrue(t.choices().isEmpty()&&t.target()==0&&!t.toggle(0),"no recipe for brick and three structural pipes");
        h.assertTrue(t.getItem(0).getCount()==3&&t.getItem(1).is(Items.BRICKS),"supplies retained");
        h.succeed();
    }
    private static void classicTable(GameTestHelper h){
        var t=(AdvancedTable)bc(h,4,2,4,"advanced_crafting_table");
        t.template(0,stack("empty_cell"));t.template(3,new ItemStack(Items.WATER_BUCKET));
        t.setItem(5,stack("empty_cell",2));t.setItem(9,new ItemStack(Items.WATER_BUCKET));
        h.runAfterDelay(3,()->{
            h.assertTrue(t.target()==500*MJ&&t.panelItem(0).is(ic("water_cell"))&&!t.canTakeItemThroughFace(5,t.getItem(5),DOWN),"Classic preview");
            t.receiveLaser(500*MJ);
        });
        h.runAfterDelay(6,()->{
            expect(h,t,15,"water_cell",1);
            h.assertTrue(t.getItem(0).is(Items.BUCKET)&&t.getItem(5).getCount()==1&&t.canTakeItemThroughFace(15,t.getItem(15),UP),"first bucket return");
            t.setItem(9,new ItemStack(Items.WATER_BUCKET));
        });
        h.runAfterDelay(8,()->h.assertTrue(t.receiveLaser(500*MJ)==500*MJ,"second water recipe accepts charge"));
        h.runAfterDelay(10,()->{
            expect(h,t,15,"water_cell",2);h.assertTrue(t.target()==0&&t.getItem(0).getCount()==2,"second bucket");h.succeed();
        });
    }
    static void advanced(GameTestHelper h){
        if(IC2Profile.classic()){classicTable(h);return;}
        var t=(AdvancedTable)bc(h,4,2,4,"advanced_crafting_table");
        t.template(0,stack("tin_ingot"));t.template(3,stack("forge_hammer"));
        t.setItem(5,stack("tin_ingot",2));t.setItem(9,stack("forge_hammer"));
        h.runAfterDelay(3,()->{
            h.assertTrue(t.target()==500*MJ&&t.panelItem(0).is(ic("tin_plate"))&&!t.canTakeItemThroughFace(5,t.getItem(5),DOWN),"advanced preview");
            t.receiveLaser(500*MJ);
            h.runAfterDelay(3,()->{
                expect(h,t,15,"tin_plate",1);
                h.assertTrue(t.getItem(0).is(ic("forge_hammer"))&&t.getItem(0).getDamageValue()==1&&t.getItem(5).getCount()==1&&t.canTakeItemThroughFace(15,t.getItem(15),UP),"hammer return");
                t.receiveLaser(500*MJ);
                h.runAfterDelay(3,()->{
                    expect(h,t,15,"tin_plate",2);h.assertTrue(t.target()==0&&t.getItem(0).getDamageValue()==2,"second plate");h.succeed();
                });
            });
        });
    }
    static void integration(GameTestHelper h){
        var t=(IntegrationTable)bc(h,4,2,4,"integration_table");
        IntegrationTable.register(new IntegrationTable.Recipe(Identifier.fromNamespaceAndPath("factorychecks","example"),SizedIngredient.of(Items.STONE,2),
            List.of(SizedIngredient.of(Items.IRON_INGOT,1),SizedIngredient.of(Items.COAL,3)),200*MJ,new ItemStack(Items.BRICKS)));
        t.setItem(0,new ItemStack(Items.STONE,3));t.setItem(2,new ItemStack(Items.COAL,6));t.setItem(8,new ItemStack(Items.IRON_INGOT));t.setItem(1,new ItemStack(Items.APPLE));
        h.runAfterDelay(3,()->{
            h.assertTrue(t.target()==0,"integration accepted unrelated");t.setItem(1,ItemStack.EMPTY);t.setChanged();
            h.runAfterDelay(3,()->{
                h.assertTrue(t.needed()==200*MJ,"integration cost");t.receiveLaser(200*MJ);
                h.runAfterDelay(3,()->{
                    h.assertTrue(t.getItem(9).is(Items.BRICKS)&&t.getItem(0).getCount()==1&&t.getItem(2).getCount()==3&&t.getItem(8).isEmpty()&&t.target()==0,"integration craft");h.succeed();
                });
            });
        });
    }
}
