package industry.check;

import industry.ic2.*;
import industry.buildcraft.*;
import static industry.ic2.IndustrialMachine.*;
import static industry.check.FactoryChecks.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import net.minecraft.world.item.crafting.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

final class TemplateChecks {
    static void auto(GameTestHelper h){run(h,false);}
    static void laser(GameTestHelper h){run(h,true);}
    private static void run(GameTestHelper h,boolean laser){
        var m=bc(h,4,2,4,laser?"advanced_crafting_table":"autoworkbench");
        var supply=FreightChecks.bin(h,2,4);
        var duct=FreightChecks.pipe(h,3,4,"wooden");
        var level=h.getLevel();var p=h.makeMockPlayer(GameType.SURVIVAL);
        p.setPos(Vec3.atCenterOf(m.getBlockPos().east()));
        var inv=p.getInventory();
        inv.setItem(0,new ItemStack(Items.OAK_PLANKS,7));
        var window=FactoryMenu.open(6,inv,m);
        var stick=level.recipeAccess().byKey(ResourceKey.create(Registries.RECIPE,Identifier.withDefaultNamespace("stick"))).orElseThrow();
        p.containerMenu=window;
        m.template(8,new ItemStack(Items.COPPER_INGOT));
        window.handlePlacement(true,false,stick,level,inv);
        h.assertTrue(m.ghost(8).isEmpty()&&!m.ghost(1).isEmpty()&&ItemStack.matches(m.ghost(1),m.ghost(4))&&m.ghost(0).isEmpty()
            &&inv.getItem(0).getCount()==7&&m.isEmpty(),"centered two-plank recipe and untouched inventory "+m.ghost(1));
        var wood=m.ghost(1).copyWithCount(2);
        supply.setItem(0,wood.copy());
        h.runAfterDelay(5,()->{
            h.assertTrue(m.isEmpty()&&!m.running()&&m.panelItem(9).is(Items.STICK),"no real inputs");
            h.assertTrue(duct.accept(2*Station.MJ,false)==2*Station.MJ&&duct.amount()==2&&supply.isEmpty(),"two planks enter pipe");
        });
        h.runAfterDelay(50,()->{
            h.assertTrue(m.countItem(wood.getItem())==2&&duct.amount()==0,"no losses before crafting");
            if(m instanceof AdvancedTable table)h.assertTrue(table.receiveLaser(600*Station.MJ)==500*Station.MJ,"laser demand");
        });
        h.runAfterDelay(270,()->{
            h.assertTrue(m.countItem(Items.STICK)==4&&m.countItem(wood.getItem())==0&&inv.getItem(0).getCount()==7,
                "one recipe finished "+m.countItem(Items.STICK));
            var buffer=bc(h,5,2,6,"filtered_buffer");
            var other=FactoryMenu.open(7,inv,buffer);p.containerMenu=other;
            other.handlePlacement(false,false,stick,level,inv);
            h.assertTrue(buffer.ghost(1).isEmpty(),"cannot overwrite unrelated ghost inventories");
            h.succeed();
        });
    }
}
