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
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.inventory.ContainerInput;

final class StationMenuChecks {
    static void layout(GameTestHelper h){
        var user=h.makeMockPlayer(GameType.SURVIVAL);
        int n=0;
        var pos=new BlockPos(4,2,4);user.snapTo(Vec3.atCenterOf(h.absolutePos(pos).west()));
        for(String name:new TreeSet<>(Layout.names())){
            if(!name.startsWith("buildcraft:"))continue;
            String id=Identifier.parse(name).getPath();
            if(BuildCraft.block(id)==null)continue;
            var m=bc(h,4,2,4,id);
            var menu=FactoryMenu.open(1,user.getInventory(),m);
            h.assertTrue(menu!=null&&menu.key.equals(name),"missing menu "+name);
            var slots=new HashSet<Integer>();
            for(var c:menu.layout.slots()){
                if(c.kind().equals("ghost"))h.assertTrue(c.i()<m.ghostCount(),name+" template "+c.i());
                if(!c.display())h.assertTrue(slots.add(c.i()),name+" duplicate "+c.i());
            }
            for(var e:menu.buttons)if(e.key().equals("vessel"))h.assertTrue(e.n()-100<m.tanks().size(),name+" tank "+e.n());
            h.assertTrue(menu.getSlot(menu.slots.size()-1).getContainerSlot()==8,"toolbar");
            menu.broadcastChanges();menu.removed(user);h.setBlock(pos,Blocks.AIR);n++;
        }
        h.assertTrue(n>=16,"missing GUI "+n);
        h.succeed();
    }
    static void vessels(GameTestHelper h){
        var user=h.makeMockPlayer(GameType.SURVIVAL);
        var m=bc(h,4,2,4,"combustion_engine");user.snapTo(Vec3.atCenterOf(m.getBlockPos().east()));
        var menu=FactoryMenu.open(1,user.getInventory(),m);user.containerMenu=menu;
        menu.setCarried(new ItemStack(Items.WATER_BUCKET));
        menu.clickMenuButton(user,0);
        h.assertTrue(m.tank(0).amount()==0&&menu.getCarried().is(Items.WATER_BUCKET),"wrong tank");
        menu.clickMenuButton(user,1);
        h.assertTrue(m.tank(1).amount()==1000&&menu.getCarried().is(Items.BUCKET),"water missing "+m.tank(1).amount()+" "+menu.getCarried());
        menu.clickMenuButton(user,1);
        h.assertTrue(m.tank(1).amount()==0&&menu.getCarried().is(Items.WATER_BUCKET),"bucket not restored");
        var cell=stack("fluid_cell");Stacks.fillCell(cell,"buildcraft:fuel_light",750);menu.setCarried(cell);
        menu.clickMenuButton(user,0);
        h.assertTrue(m.tank(0).amount()==750&&Stacks.volume(menu.getCarried())==0,"IC2 to BC");
        menu.clickMenuButton(user,0);
        h.assertTrue(m.tank(0).amount()==0&&Stacks.volume(menu.getCarried())==750&&Stacks.fluid(menu.getCarried()).equals("buildcraft:fuel_light"),"BC to IC2");
        menu.setCarried(new ItemStack(Items.BUCKET));m.tank(2).fill("buildcraft:oil_residue",800,true);
        menu.clickMenuButton(user,2);
        h.assertTrue(m.tank(2).amount()==800&&menu.getCarried().is(Items.BUCKET),"partial bucket destroyed fluid");
        h.succeed();
    }
    static void display(GameTestHelper h){
        var user=h.makeMockPlayer(GameType.SURVIVAL);
        var d=(ItemDuct)bc(h,2,2,2,"diamond_wooden_transport_pipe");user.snapTo(Vec3.atCenterOf(d.getBlockPos().east()));
        var a=FactoryMenu.open(1,user.getInventory(),d);user.containerMenu=a;
        a.setCarried(new ItemStack(Items.APPLE,8));a.clicked(0,0,ContainerInput.PICKUP,user);
        h.assertTrue(!d.ghost(0).isEmpty()&&a.getCarried().getCount()==8&&d.isEmpty(),"filter is sample");
        a.clickMenuButton(user,2);a.broadcastChanges();
        h.assertTrue(a.data.val(Readings.MODE)==2,"mode cycle");
        var table=(AssemblyTable)bc(h,2,2,4,"assembly_table");
        table.setItem(0,new ItemStack(Items.CLOCK));table.refresh();
        var menu=FactoryMenu.open(1,user.getInventory(),table);user.containerMenu=menu;
        h.assertTrue(menu.getSlot(12).getItem().is(BuildCraft.item("timer")),"no timer preview");
        menu.clicked(12,0,ContainerInput.PICKUP,user);
        h.assertTrue(menu.getCarried().isEmpty()&&table.getItem(0).is(Items.CLOCK),"stole preview");
        menu.clickMenuButton(user,0);menu.broadcastChanges();
        h.assertTrue(menu.data.val(Readings.DETAIL)==3&&menu.data.decimal(Readings.K)==500,"timer not active");
        h.succeed();
    }
}
