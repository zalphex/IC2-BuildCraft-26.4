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
final class TradeChecks {
    static Trade shop(GameTestHelper h){
        var m=(Trade)put(h,4,2,4,"trade_o_mat");
        m.setItem(Trade.DEMAND,new ItemStack(Items.EMERALD,2));m.setItem(Trade.OFFER,new ItemStack(Items.DIAMOND,4));
        m.setItem(INPUT,new ItemStack(Items.EMERALD,2));return m;
    }
    static void trade(GameTestHelper h){
        var store=put(h,4,2,3,"item_buffer_2");
        for(int i=1;i<9;i++)store.setItem(i,new ItemStack(Items.DIRT,64));
        store.setItem(0,new ItemStack(Items.DIAMOND,8));var m=shop(h);
        h.runAfterDelay(5,()->{
            expect(h,store,0,"minecraft:diamond",8);expect(h,m,INPUT,"minecraft:emerald",2);
            h.assertTrue(m.trades()==0,"trade aborted with blocked payment");
            store.setItem(1,ItemStack.EMPTY);
        });
        h.runAfterDelay(10,()->{
            expect(h,store,0,"minecraft:diamond",4);expect(h,store,1,"minecraft:emerald",2);
            expect(h,m,OUT,"minecraft:diamond",4);
            h.assertTrue(m.trades()==1&&m.getItem(INPUT).isEmpty(),"trade committed once");h.succeed();
        });
    }
    static void safe(GameTestHelper h){
        var p=h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var safe=(Trade)put(h,4,2,3,"personal_chest");
        safe.claim(p);safe.setItem(0,new ItemStack(Items.DIAMOND,8));
        var m=shop(h);
        var terminal=(Trade)put(h,7,2,4,"trading_terminal");
        h.runAfterDelay(4,()->{
            h.assertTrue(m.trades()==0&&safe.inventoryEndpoint()==null&&safe.itemHandler(Direction.DOWN)==null&&!safe.canRemove(p),"private inventory locked");
            m.claim(p);m.wireless(p);
            h.assertTrue(((Trade)copy(h,safe)).manage(p)&&terminal.offers().contains(m),"persisted owner and wireless listing");
        });
        h.runAfterDelay(10,()->{
            h.assertTrue(m.trades()==1,"private stock for same owner");expect(h,safe,1,"minecraft:emerald",2);h.succeed();
        });
    }
    static void energy(GameTestHelper h){
        var m=(Trade)put(h,4,2,4,"energy_o_mat",Direction.EAST);
        var src=put(h,3,2,4,"batbox",Direction.EAST);src.putEnergy(3000);
        var sink=put(h,5,2,4,"batbox",Direction.EAST);
        var bank=put(h,4,2,3,"item_buffer_2");
        m.setItem(Trade.DEMAND,new ItemStack(Items.EMERALD));
        h.runAfterDelay(8,()->{
            h.assertTrue(sink.energy()==0&&src.energy()==3000,"no energy without payment");
            m.setItem(INPUT,new ItemStack(Items.EMERALD));
        });
        h.runAfterDelay(55,()->{
            h.assertTrue(m.paid()==0&&m.energy()==0&&sink.energy()==1000&&src.energy()==2000,"paid energy exactly 1000 EU, sent "+sink.energy());
            expect(h,bank,0,"minecraft:emerald",1);h.succeed();
        });
    }
}
