package industry.check;

import industry.ic2.*;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.*;
import net.minecraft.world.level.storage.TagValueInput;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import static industry.check.IndustrialChecks.*;

final class ReactorAccessChecks {
    static void ports(GameTestHelper h){
        var core=(Reactor)put(h,3,2,3,"nuclear_reactor");
        var chamber=put(h,4,2,3,"reactor_chamber");
        var vent=stack("heat_vent");ComponentItem.wear(vent,31);
        var resource=ItemResource.of(vent);
        var cell=ItemResource.of(stack("fluid_cell"));
        core.setItem(0,vent);
        core.setItem(Reactor.COLD_EMPTY,cell.toStack());
        var bottom=Transport.items(h.getLevel(),core.getBlockPos(),Direction.DOWN);
        var side=Transport.items(h.getLevel(),chamber.getBlockPos(),Direction.EAST);
        try(var tx=Transaction.openRoot()){
            h.assertTrue(bottom.extract(resource,1,tx)==0,"container output below has priority");
            h.assertTrue(side.extract(resource,1,tx)==1,"hot vent accessible through chamber");
        }
        h.assertTrue(ComponentItem.wear(core.getItem(0))==31,"rollback preserves component");
        try(var tx=Transaction.openRoot()){
            h.assertTrue(bottom.extract(cell,1,tx)==1&&bottom.extract(resource,1,tx)==1,"bottom priority ends with last cell");
            tx.commit();
        }
        h.assertTrue(core.getItem(0).isEmpty()&&core.getItem(Reactor.COLD_EMPTY).isEmpty(),"committed output");
        try(var tx=Transaction.openRoot()){
            h.assertTrue(side.insert(0,resource,2,tx)==1,"one vent per slot");
            h.assertTrue(side.insert(ItemResource.of(stack("depleted_uranium_fuel_rod")),1,tx)==0,"depleted rods are output only");
            tx.commit();
        }
        h.runAfterDelay(23,()->{
            h.assertTrue(side.size()==28&&core.columns()==4,"existing handler follows chamber resize");
            h.assertTrue(ComponentItem.wear(core.getItem(0))<31,"returned vent cools");
            h.succeed();
        });
    }

    static void shell(GameTestHelper h){
        var center=new net.minecraft.core.BlockPos(5,2,5);
        var core=(Reactor)put(h,5,2,5,"nuclear_reactor");
        for(var d:Direction.values()){
            var p=center.relative(d);
            put(h,p.getX(),p.getY(),p.getZ(),"reactor_chamber");
        }
        for(var p:net.minecraft.core.BlockPos.betweenClosed(center.offset(-2,-2,-2),center.offset(2,2,2))){
            if(p.distChessboard(center)==2)put(h,p.getX(),p.getY(),p.getZ(),"reactor_vessel");
        }
        var left=put(h,3,2,5,"reactor_fluid_port");
        var right=put(h,7,2,5,"reactor_fluid_port");
        var supply=put(h,2,2,5,"iron_tank");
        var sink=put(h,8,2,5,"iron_tank");
        left.setItem(IndustrialMachine.UPGRADE,RouterChecks.directed("fluid_pulling",Direction.WEST,1));
        right.setItem(IndustrialMachine.UPGRADE,RouterChecks.directed("fluid_ejector",Direction.EAST,1));
        supply.tank(0).fill("ic2:coolant",600,true);
        core.tank(1).fill("ic2:hot_coolant",600,true);
        h.runAfterDelay(37,()->{
            h.assertTrue(core.fluidCooled()&&core.tank(0).available("ic2:coolant")==600&&supply.tank(0).amount()==0,"port pulling");
            h.assertTrue(sink.tank(0).available("ic2:hot_coolant")==600&&core.tank(1).amount()==0,"port ejection");
            var cached=Transport.fluids(h.getLevel(),right.getBlockPos(),Direction.EAST);
            h.setBlock(new net.minecraft.core.BlockPos(6,4,5),net.minecraft.world.level.block.Blocks.AIR);
            h.runAfterDelay(23,()->{
                h.assertTrue(!core.fluidCooled()&&left.fluidEndpoint()==null&&right.fluidEndpoint()==null,"unformed");
                core.tank(1).fill("ic2:hot_coolant",100,true);
                try(var tx=Transaction.openRoot()){
                    h.assertTrue(cached.insert(Transport.fluid("ic2:coolant"),100,tx)==0
                        &&cached.extract(Transport.fluid("ic2:hot_coolant"),100,tx)==0,"closed tanks through pre-existing handler");
                }
                put(h,6,4,5,"reactor_vessel");
                h.runAfterDelay(26,()->{
                    h.assertTrue(core.fluidCooled()&&sink.tank(0).available("ic2:hot_coolant")==700,"port resumes after repair");
                    h.succeed();
                });
            });
        });
    }

    static void indicators(GameTestHelper h){
        for(String name:new String[]{"uranium_fuel_rod","quad_mox_fuel_rod"}){
            var fresh=stack(name);var used=fresh.copy();
            ComponentItem.wear(used,ComponentItem.limit(used)-1);
            h.assertTrue(Upgrade.meta(fresh)==0&&Upgrade.meta(used)==1&&VariantChecks.accepts(fresh,used,0,1)
                &&!VariantChecks.accepts(fresh,used,1,0),"fresh versus spent metadata "+name);
            h.assertTrue(fresh.isBarVisible()&&fresh.getBarWidth()==13&&used.getBarWidth()==0
                &&fresh.getBarColor()!=used.getBarColor(),"durability bar "+name);
        }
        var core=(Reactor)put(h,3,2,3,"nuclear_reactor");
        var cell=stack("heat_storage");
        var world=h.getLevel();var registry=world.registryAccess();
        var cold=cell.getTooltipLines(Item.TooltipContext.of(world),null,TooltipFlag.NORMAL);
        ComponentItem.wear(cell,23);
        var warm=cell.getTooltipLines(Item.TooltipContext.of(world),null,TooltipFlag.NORMAL);
        h.assertTrue(warm.size()==cold.size()+2&&warm.stream().map(Component::getString).anyMatch(s->s.contains("9977/10000")),"heat warning and durability");
        core.setItem(0,cell);
        var tag=core.saveCustomOnly(registry);tag.putInt("Heat",3200);
        core.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,registry,tag));
        h.runAfterDelay(3,()->{
            var display=core.getUpdateTag(registry);
            h.assertTrue(display.getIntOr("HeatBand",0)==3&&!display.contains("Items"),"particles use heat band only");
            var coldTag=core.saveCustomOnly(registry);coldTag.putInt("Heat",1999);
            core.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,registry,coldTag));
            h.runAfterDelay(3,()->{
                h.assertTrue(!core.getUpdateTag(registry).contains("HeatBand"),"no particles below smoke threshold");
                h.succeed();
            });
        });
    }

    static void injector(GameTestHelper h){
        var core=(Reactor)put(h,3,2,3,"nuclear_reactor");
        put(h,4,2,3,"reactor_chamber");
        var rci=put(h,5,2,3,"rci_lzh",Direction.EAST);
        var supply=put(h,6,2,3,"item_buffer_2");
        supply.setItem(0,new ItemStack(Items.REDSTONE_BLOCK,4));
        supply.setItem(1,new ItemStack(Items.LAPIS_BLOCK,2));
        rci.setItem(IndustrialMachine.UPGRADE,RouterChecks.directed("pulling",Direction.EAST,1));
        rci.putEnergy(3000);
        var cond=stack("lzh_condensator");ComponentItem.wear(cond,85000);
        core.setItem(0,cond);
        h.runAfterDelay(6,()->{
            h.assertTrue(rci.running()&&rci.energy()==3000&&ComponentItem.wear(cond)==85000,"armed at exactly 85 percent");
            h.assertTrue(rci.getItem(0).getCount()==2&&supply.getItem(0).getCount()==4,"only lapis pulled");
            ComponentItem.wear(cond,85001);
            h.runAfterDelay(3,()->{
                h.assertTrue(ComponentItem.wear(cond)==0&&rci.energy()==2000&&rci.getItem(0).getCount()==1,"chamber injection");
                h.setBlock(new net.minecraft.core.BlockPos(4,2,3),net.minecraft.world.level.block.Blocks.AIR);
                ComponentItem.wear(cond,85002);
                h.runAfterDelay(3,()->{
                    h.assertTrue(!rci.running()&&rci.energy()==2000&&ComponentItem.wear(cond)==85002,"disconnected chamber");
                    h.succeed();
                });
            });
        });
    }
}
