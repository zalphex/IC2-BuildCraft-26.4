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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.level.GameType;
import static industry.ic2.Handheld.Device.*;
import static industry.ic2.Readings.*;

final class HandChecks {
    static Handheld open(Player p,Handheld.Device d,BlockPos pos){
        return (Handheld)Handheld.provider(d,p,InteractionHand.MAIN_HAND,pos).createMenu(4,p.getInventory(),p);
    }
    static void tools(GameTestHelper h){
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        var box=stack("tool_box");
        p.setItemInHand(InteractionHand.MAIN_HAND,box);
        var ui=open(p,TOOLS,null);
        ui.clicked(36,0,ContainerInput.PICKUP,p);
        h.assertTrue(ui.getCarried().isEmpty()&&ui.stillValid(p),"toolbox moved while open");
        ui.setCarried(stack("drill"));ui.clicked(0,0,ContainerInput.PICKUP,p);
        h.assertTrue(ui.getCarried().isEmpty()&&ui.getSlot(0).getItem().is(ic("drill")),"drill rejected");
        ui.clicked(0,0,ContainerInput.SWAP,p);
        h.assertTrue(ui.getSlot(0).hasItem()&&p.getMainHandItem()==box,"number key exchanged the held case");
        h.assertTrue(!ui.getSlot(2).mayPlace(stack("tool_box"))&&!ui.getSlot(2).mayPlace(stack("plutonium")),"nested or radioactive tool");
        ui.removed(p);var reopened=open(p,TOOLS,null);
        h.assertTrue(reopened.getSlot(0).getItem().is(ic("drill")),"case did not retain drill");
        reopened.quickMoveStack(p,0);
        h.assertTrue(!reopened.getSlot(0).hasItem()&&p.getInventory().getItem(9).is(ic("drill")),"move out");
        p.setItemInHand(InteractionHand.MAIN_HAND,stack("containment_box"));
        h.assertTrue(!reopened.stillValid(p),"invalid carried menu remained open");
        var vault=open(p,SHIELD,null);
        h.assertTrue(vault.getSlot(11).mayPlace(stack("dual_uranium_fuel_rod"))&&vault.getSlot(4).mayPlace(stack("small_plutonium"))
            &&!vault.getSlot(1).mayPlace(stack("drill")),"radioactive items only");h.succeed();
    }
    static void seed(GameTestHelper h){
        var p=h.makeMockPlayer(GameType.SURVIVAL);var item=stack("cropnalyzer");Charge.set(item,10000);
        p.setItemInHand(InteractionHand.MAIN_HAND,item);
        var reader=open(p,CROPS,null);var bag=new CropCard.Seed(CropCard.byName("wheat"),1,18,17,13,0).bag();
        read(h,reader,item,bag,0);
    }
    private static void read(GameTestHelper h,Handheld reader,ItemStack analyzer,ItemStack input,int step){
        reader.getSlot(0).set(input);
        h.runAfterDelay(1,()->{
            reader.broadcastChanges();
            var out=reader.getSlot(1).getItem();var seed=CropCard.Seed.from(out);
            h.assertTrue(seed!=null&&seed.scan()==step+1&&seed.growth()==18&&seed.resistance()==13&&
                Charge.get(analyzer)==new int[]{9990,9900,9000,0}[step],"seed scan "+step+" EU="+Charge.get(analyzer));
            if(step==3)h.succeed();
            else read(h,reader,analyzer,reader.getSlot(1).remove(1),step+1);
        });
    }
    static void meter(GameTestHelper h){
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        var source=put(h,1,1,2,"batbox",Direction.EAST);source.putEnergy(4000);
        for(int x=2;x<7;x++)put(h,x,1,2,"copper_cable");
        put(h,7,1,2,"batbox",Direction.EAST);
        p.setItemInHand(InteractionHand.MAIN_HAND,stack("meter"));
        var pos=h.absolutePos(new BlockPos(4,1,2));
        var m=open(p,METER,pos);
        for(int i=1;i<=21;i++)h.runAfterDelay(i,m::broadcastChanges);
        h.runAfterDelay(8,()->{
            h.assertTrue(m.data.val(B)==31&&m.data.val(C)==31&&m.data.decimal(D)==31,"delivered packet "+m.data.decimal(D));
            m.clickMenuButton(p,3);
        });
        h.runAfterDelay(14,()->{
            h.assertTrue(m.data.decimal(D)==1,"voltage tier 1");
            m.clickMenuButton(p,2);
        });
        h.runAfterDelay(22,()->{
            h.assertTrue(m.data.val(A)>0&&m.data.decimal(D)==0,"wire cannot accumulate");
            m.removed(p);h.succeed();
        });
    }
    static void filters(GameTestHelper h){
        var p=h.makeMockPlayer(GameType.SURVIVAL);var item=stack("advanced_ejector_upgrade");
        p.setItemInHand(InteractionHand.MAIN_HAND,item);
        var ui=open(p,FILTER,null);
        ui.setCarried(stack("tin_dust",6));
        ui.clicked(3,0,ContainerInput.PICKUP,p);
        h.assertTrue(ui.getCarried().getCount()==6&&Upgrade.patterns(item,9).get(3).getCount()==1,"ghost filter");
        ui.clickMenuButton(p,0);ui.clickMenuButton(p,2);ui.clickMenuButton(p,2);
        h.assertTrue(data(item).getIntOr("meta",0)==1&&data(item).getIntOr("nbt",0)==2,"advanced filter configuration");
        h.assertTrue(!ui.getSlot(3).mayPickup(p)&&ui.quickMoveStack(p,3).isEmpty(),"example escaped");h.succeed();
    }
    static void scan(GameTestHelper h){
        var p=h.makeMockPlayer(GameType.SURVIVAL);p.setPos(net.minecraft.world.phys.Vec3.atCenterOf(h.absolutePos(new BlockPos(3,2,3))));
        p.setItemInHand(InteractionHand.MAIN_HAND,stack("scanner"));
        h.setBlock(new BlockPos(2,1,2),Blocks.DIAMOND_ORE);h.setBlock(new BlockPos(3,1,2),Blocks.DIAMOND_ORE);
        var ui=open(p,SCAN,null);
        boolean found=false;
        for(int i=0;i<ui.data.val(A);i++)if(BuiltInRegistries.ITEM.byId(ui.data.val(i*2))==Items.DIAMOND_ORE)found|=ui.data.val(i*2+1)>=2;
        h.assertTrue(found,"diamond ore count");h.succeed();
    }
}
