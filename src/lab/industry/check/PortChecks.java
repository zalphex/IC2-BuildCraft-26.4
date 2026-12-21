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

import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

final class PortChecks {
    static void pricing(GameTestHelper h){
        var m=put(h,3,2,4,"trade_o_mat");var w=h.getLevel();
        var gem=new ItemStack(Items.DIAMOND,3);var ingot=new ItemStack(Items.GOLD_INGOT);
        m.setItem(Trade.DEMAND,gem);m.setItem(Trade.OFFER,ingot);
        var handler=Transport.items(w,m.getBlockPos(),null);
        h.assertTrue(handler!=null&&handler.size()==2&&handler.getAmountAsInt(0)==0&&handler.getAmountAsInt(1)==0,"only public trading slots visible");
        var diamonds=ItemResource.of(Items.DIAMOND);var gold=ItemResource.of(Items.GOLD_INGOT);
        try(var tx=Transaction.openRoot()){
            h.assertTrue(handler.extract(diamonds,3,tx)==0&&handler.extract(gold,1,tx)==0,"cannot take price");
            h.assertTrue(handler.insert(diamonds,4,tx)==4&&handler.extract(diamonds,4,tx)==0,"payment stays in");
            h.assertTrue(handler.insert(gold,2,tx)==0,"filter");
            tx.commit();
        }
        m.setItem(OUT,new ItemStack(Items.GOLD_INGOT,2));
        try(var tx=Transaction.openRoot()){
            h.assertTrue(handler.extract(gold,8,tx)==2,"output only");tx.commit();
        }
        h.assertTrue(m.getItem(INPUT).getCount()==4&&m.getItem(Trade.DEMAND).getCount()==3&&m.getItem(Trade.OFFER).getCount()==1,"price preserved");
        var safe=put(h,1,2,4,"personal_chest");
        h.assertTrue(Transport.items(w,safe.getBlockPos(),null)==null,"no capability on private chest");
        h.succeed();
    }
    static void faces(GameTestHelper h){
        var m=put(h,4,2,4,"iron_furnace");
        var all=m.itemHandler(null);var up=m.itemHandler(Direction.UP);var side=m.itemHandler(Direction.NORTH);
        var fuel=ItemResource.of(Items.COAL);var ore=ItemResource.of(Items.RAW_COPPER);
        try(var tx=Transaction.openRoot()){
            h.assertTrue(up.insert(fuel,2,tx)==0&&side.insert(ore,2,tx)==0,"direction is respected");
            h.assertTrue(all.insert(ore,6,tx)==6&&all.insert(fuel,3,tx)==3,"unsided uses allowed faces");
            h.assertTrue(all.extract(ore,1,tx)==0&&all.extract(fuel,1,tx)==0,"no stealing input");
            h.assertTrue(up.getAmountAsInt(0)==6&&side.getAmountAsInt(1)==3,"same journal");
        }
        h.assertTrue(m.isEmpty()&&side.getAmountAsInt(1)==0,"rolled back on all faces");
        var core=put(h,5,2,5,"nuclear_reactor");
        var inventory=core.itemHandler(null);
        h.assertTrue(inventory.size()==22,"no dormant columns");
        put(h,6,2,5,"reactor_chamber");
        h.runAfterDelay(26,()->{
            h.assertTrue(inventory.size()==28,"dynamic columns "+inventory.size());
            h.setBlock(6,2,5,Blocks.AIR);
            h.runAfterDelay(23,()->{
                h.assertTrue(inventory.size()==22,"columns shrink");
                h.succeed();
            });
        });
    }
    static void remoteMiner(GameTestHelper h){
        var p=new BlockPos(79215,156,75820);var w=h.getLevel();
        w.setChunkForced(p.getX()>>4,p.getZ()>>4,true);w.getChunk(p);
        launch(h,p);
    }
    private static void launch(GameTestHelper h,BlockPos p){
        var w=h.getLevel();
        if(!w.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(p))){
            h.runAfterDelay(1,()->launch(h,p));return;
        }
        var target=p.offset(-32,-1,-32);
        w.setBlockAndUpdate(target,Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState());
        w.setBlockAndUpdate(p.east(),Blocks.CHEST.defaultBlockState());
        w.setBlockAndUpdate(p,((BlockItem)ic("advanced_miner")).getBlock().defaultBlockState());
        var m=(Miner)w.getBlockEntity(p);
        m.putEnergy(512);var s=stack("advanced_scanner");charge(s,Charge.capacity(s));
        m.setItem(Miner.SCANNER,s);
        h.runAfterDelay(10,()->{
            w.setChunkForced(p.getX()>>4,p.getZ()>>4,false);
            verify(h,m,target,0);
        });
    }
    private static void verify(GameTestHelper h,Miner m,BlockPos target,int age){
        if(m.energy()>0){
            h.assertTrue(age<3500&&m.scanPosition()==null,"paused before mining target");
            h.runAfterDelay(1,()->verify(h,m,target,age+1));return;
        }
        var w=h.getLevel();var box=(ChestBlockEntity)w.getBlockEntity(m.getBlockPos().east());
        h.assertTrue(m.scanPosition().equals(target)&&w.isEmptyBlock(target)&&box.countItem(Items.DIAMOND)==1,"one block and one gem");
        var s=m.getItem(Miner.SCANNER);
        h.assertTrue(Charge.get(s)==Charge.capacity(s)-64,"single scan cost");
        h.runAfterDelay(3,()->{
            h.assertTrue(m.workChunks()==0,"no lingering mining frontier");w.removeBlock(m.getBlockPos(),false);h.succeed();
        });
    }
}
