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
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.level.GameType;

final class MenuChecks {
    static void panels(GameTestHelper h){
        var user=h.makeMockPlayer(GameType.SURVIVAL);
        int n=0;
        for(var name:new TreeSet<>(Layout.names())){
            if(!name.startsWith("ic2:")||name.startsWith("ic2:hand/"))continue;
            var id=name.replace("_owner","").replace("ic2:classic_","ic2:");
            boolean classic=IC2Profile.classic();
            if(name.startsWith("ic2:classic_")&&!classic||classic&&Layout.names().contains("ic2:classic_"+name.substring(4)))continue;
            if(classic&&id.equals("ic2:nuke"))continue;
            var m=put(h,4,2,4,id);
            if(m instanceof Trade t&&(name.endsWith("_owner")||t.personal()))t.claim(user);
            var menu=FactoryMenu.open(1,user.getInventory(),m);
            h.assertTrue(menu!=null&&menu.key.equals(name),"did not resolve "+name);
            var all=new HashSet<Integer>();
            for(var c:menu.layout.slots()){
                if(c.kind().equals("ghost"))h.assertTrue(c.i()<m.ghostCount(),name+" template "+c.i());
                if(!c.display()&&!c.kind().equals("armor"))h.assertTrue(all.add(c.i()),name+" duplicate "+c.i());
            }
            for(var d:menu.layout.draw())if(d.kind().equals("tank"))h.assertTrue(d.n()<m.tanks().size(),name+" missing tank "+d.n());
            menu.broadcastChanges();menu.removed(user);
            h.setBlock(new BlockPos(4,2,4),Blocks.AIR);
            n++;
        }
        h.assertTrue(n==(IC2Profile.classic()?97:98),"panels "+n);h.succeed();
    }
    static void data(GameTestHelper h){
        var m=put(h,2,1,1,"mfsu");
        var user=h.makeMockPlayer(GameType.SURVIVAL);
        m.putEnergy(39999991);
        var menu=FactoryMenu.open(1,user.getInventory(),m);
        var from=menu.data;
        from.put(Readings.C,-333333);from.putDouble(Readings.F,Double.MIN_NORMAL);
        Readings to=new Readings(from.getCount()/2);
        for(int i=0;i<from.getCount();i++)to.set(i,(short)from.get(i));
        h.assertTrue(to.val(Readings.ENERGY)==39999991&&to.val(Readings.CAPACITY)==40000000&&to.val(Readings.C)==-333333&&to.decimal(Readings.F)==Double.MIN_NORMAL,"damaged int or float");
        h.succeed();
    }
    static void ghosts(GameTestHelper h){
        var m=put(h,2,2,2,"batch_crafter");
        var p=h.makeMockPlayer(GameType.CREATIVE);
        p.setPos(net.minecraft.world.phys.Vec3.atCenterOf(m.getBlockPos()));
        var menu=FactoryMenu.open(1,p.getInventory(),m);
        var diamonds=new ItemStack(Items.DIAMOND,5);
        menu.setCarried(diamonds);
        menu.clicked(0,0,ContainerInput.PICKUP,p);
        h.assertTrue(m.ghost(0).is(Items.DIAMOND)&&m.ghost(0).getCount()==1,"missing template");
        menu.setCarried(ItemStack.EMPTY);
        for(var mode:List.of(ContainerInput.SWAP,ContainerInput.CLONE,ContainerInput.THROW,ContainerInput.PICKUP_ALL))menu.clicked(0,0,mode,p);
        h.assertTrue(p.getInventory().isEmpty()&&menu.getCarried().isEmpty()&&menu.quickMoveStack(p,0).isEmpty()&&m.isEmpty(),"copied template");
        h.assertTrue(!menu.canDragTo(menu.getSlot(0))&&!menu.clickMenuButton(p,0),"unexpected action");
        h.succeed();
    }
    static void privateSlots(GameTestHelper h){
        var trader=(Trade)put(h,2,2,2,"trade_o_mat");
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        p.setPos(net.minecraft.world.phys.Vec3.atCenterOf(trader.getBlockPos()));
        trader.setItem(Trade.DEMAND,new ItemStack(Items.GOLD_INGOT));
        trader.setItem(Trade.OFFER,new ItemStack(Items.DIAMOND,5));
        var view=FactoryMenu.open(2,p.getInventory(),trader);
        h.assertTrue(view.buttons.isEmpty(),"owner action leaked");
        view.clicked(1,0,ContainerInput.PICKUP,p);
        view.clicked(0,0,ContainerInput.SWAP,p);
        h.assertTrue(p.getInventory().isEmpty()&&view.getCarried().isEmpty()&&view.quickMoveStack(p,1).isEmpty(),"trade stock leaked");
        trader.claim(p);
        var own=FactoryMenu.open(3,p.getInventory(),trader);
        own.clicked(1,0,ContainerInput.PICKUP,p);
        h.assertTrue(own.getCarried().getCount()==5&&trader.getItem(Trade.OFFER).isEmpty(),"owner blocked");h.succeed();
    }
    static void bench(GameTestHelper h){
        var m=put(h,2,2,2,"industrial_workbench");
        m.setItem(0,new ItemStack(Items.OAK_LOG,2));
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        p.setPos(net.minecraft.world.phys.Vec3.atCenterOf(m.getBlockPos()));
        var menu=FactoryMenu.open(1,p.getInventory(),m);
        int slot=31;
        h.assertTrue(menu.getSlot(slot).getItem().is(Items.OAK_PLANKS),"wrong preview");
        menu.clicked(slot,0,ContainerInput.PICKUP,p);
        menu.clicked(slot,0,ContainerInput.PICKUP,p);
        menu.clicked(slot,0,ContainerInput.PICKUP,p);
        h.assertTrue(menu.getCarried().getCount()==8&&m.getItem(0).isEmpty()&&menu.getSlot(slot).getItem().isEmpty(),"craft consumed wrong quantity");
        h.succeed();
    }
    static void box(GameTestHelper h){
        var m=put(h,2,2,2,"iridium_storage_box");
        m.setItem(125,new ItemStack(Items.BRICK,64));
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        p.setPos(net.minecraft.world.phys.Vec3.atCenterOf(m.getBlockPos()));
        var menu=FactoryMenu.open(7,p.getInventory(),m);
        h.assertTrue(menu.slots.size()==162,"undersized storage UI");
        menu.quickMoveStack(p,125);
        h.assertTrue(m.getItem(125).isEmpty()&&p.getInventory().getItem(8).getCount()==64,"last slot unreachable");
        menu.quickMoveStack(p,161);
        h.assertTrue(p.getInventory().isEmpty()&&m.getItem(0).getCount()==64,"shift insert");
        h.succeed();
    }
}
