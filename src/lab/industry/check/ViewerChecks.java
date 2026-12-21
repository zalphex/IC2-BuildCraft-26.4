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


final class ViewerChecks {
    static void examples(GameTestHelper h){
        var m=put(h,4,2,4,"batch_crafter");
        var user=LabPlayers.survival(h);
        user.setPos(net.minecraft.world.phys.Vec3.atCenterOf(m.getBlockPos().east()));
        var screen=FactoryMenu.open(6,user.getInventory(),m);
        user.containerMenu=screen;
        int n=0;
        var level=h.getLevel();
        for(var sample:RecipeExamples.all()){
            var key=sample.id().identifier();
            h.assertTrue(new RecipeChoice(6,n,key).apply(user),"viewer example rejected "+key);
            var contents=java.util.stream.IntStream.range(0,9).mapToObj(m::ghost).toList();
            var expected=Craft.craft(level,3,3,contents,sample.value());
            var actual=Craft.craft(level,3,3,contents,null);
            h.assertTrue(expected!=null&&actual!=null&&ItemStack.matches(expected.result(),actual.result()),"special output "+key);
            n++;
        }
        h.assertTrue(IC2Profile.classic()?n==4:n>9,"viewer examples "+n);
        for(String invalid:List.of("jetpack/ic2/quantum_chestplate","jetpack/ic2/jetpack","jetpack/ic2/jetpack_electric",
            "jetpack/no/no","jetpack//","jetpack/minecraft/stone","jetpack/minecraft/diamond_boots")){
            h.assertTrue(!new RecipeChoice(6,n,Identifier.parse("ic2:example/"+invalid)).apply(user),"bad example "+invalid);
        }
        for(String id:List.of("ic2:jetpack_electric","ic2:jetpack","ic2:quantum_chestplate","minecraft:diamond_chestplate")){
            var pack=stack("jetpack_electric");
            Charge.set(pack,23999);
            var grid=List.of(pack,stack("jetpack_attachment_plate"),of(id));
            var recipe=Craft.craft(level,3,1,grid,null);
            if(!IC2Profile.classic()&&id.equals("minecraft:diamond_chestplate")){
                h.assertTrue(recipe!=null&&flag(recipe.result(),"ic2_jetpack")&&stored(recipe.result())==23999,"keeps charge");
            }else h.assertTrue(recipe==null,"cannot attach pack to "+id);
        }
        user.containerMenu=user.inventoryMenu;
        h.succeed();
    }
    static void choose(GameTestHelper h){
        var m=put(h,4,2,4,"batch_crafter");
        var user=LabPlayers.survival(h);
        var storage=user.getInventory();
        storage.setItem(0,new ItemStack(Items.DIAMOND,3));
        user.setPos(net.minecraft.world.phys.Vec3.atCenterOf(m.getBlockPos().east()));
        var screen=FactoryMenu.open(6,storage,m);user.containerMenu=screen;
        var id=Identifier.withDefaultNamespace("stick");
        m.template(5,new ItemStack(Items.COAL));
        h.assertTrue(!new RecipeChoice(7,1,id).apply(user),"different window");
        h.assertTrue(!new RecipeChoice(6,2,Identifier.parse("ic2:invalid_recipe_for_transfer")).apply(user),"unknown recipe");
        h.assertTrue(m.ghost(5).is(Items.COAL),"rejections cannot clear a pattern");
        var change=new RecipeChoice(6,3,id);
        h.assertTrue(change.apply(user)&&m.ghost(5).isEmpty()&&!m.ghost(1).isEmpty()
            &&ItemStack.matches(m.ghost(1),m.ghost(4))&&m.isEmpty(),"recipe becomes a centered pattern");
        h.assertTrue(storage.getItem(0).getCount()==3&&m.ghost(1).getCount()==1,"no physical exchange");
        var old=user.position();
        user.setPos(old.add(32,0,0));
        h.assertTrue(!change.apply(user),"far from window");
        user.setPos(old);
        var other=put(h,6,2,4,"industrial_workbench");
        user.containerMenu=FactoryMenu.open(6,storage,other);
        h.assertTrue(!change.apply(user)&&other.isEmpty(),"cannot create items on workbench");
        user.containerMenu=user.inventoryMenu;
        h.assertTrue(!change.apply(user),"closed");
        h.succeed();
    }
}
