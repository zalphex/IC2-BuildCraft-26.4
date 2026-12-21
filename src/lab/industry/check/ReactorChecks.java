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

import static industry.ic2.ComponentItem.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.*;
import net.neoforged.neoforge.capabilities.*;

final class ReactorChecks {
    static void pulses(GameTestHelper h) {
        var reactor=(Reactor)put(h,4,2,4,"nuclear_reactor");
        put(h,5,2,4,"reactor_chamber");
        var battery=put(h,6,2,4,"batbox",Direction.EAST);
        h.setBlock(5,3,4,Blocks.REDSTONE_BLOCK);
        reactor.setItem(0,stack("uranium_fuel_rod"));
        reactor.setItem(1,stack("uranium_fuel_rod"));
        reactor.setItem(2,stack("neutron_reflector"));
        reactor.setItem(3,stack("heat_plating"));
        h.runAfterDelay(26,()->{
            int n=wear(reactor.getItem(0));
            h.assertTrue(reactor.enabled()&&reactor.columns()==4,"chamber signal + capacity");
            h.assertTrue(n>0&&wear(reactor.getItem(2))==n,"reflector wear");
            h.assertTrue(reactor.produced()==25&&reactor.heat()==36*n&&reactor.targetHeat()==12000,
                "two singles and reflector: EU "+reactor.produced()+" heat "+reactor.heat()+" / "+reactor.targetHeat()+" cycles "+n);
            h.assertTrue(battery.energy()>0,"chamber EU output");
            h.setBlock(5,3,4,Blocks.AIR);
            h.setBlock(5,2,4,Blocks.AIR);
            h.runAfterDelay(23,()->{
                h.assertTrue(!reactor.enabled()&&reactor.produced()==0&&reactor.columns()==3,"stop + resize");
                h.assertTrue(reactor.getItem(3).isEmpty()&&wear(reactor.getItem(0))==n,"eject unused column");
                h.succeed();
            });
        });
    }
    static void cooling(GameTestHelper h) {
        var core=(Reactor)put(h,3,2,3,"nuclear_reactor");
        h.setBlock(4,2,3,Blocks.REDSTONE_BLOCK);
        core.setItem(0,stack("dual_uranium_fuel_rod"));
        core.setItem(1,stack("heat_vent"));
        core.setItem(9,stack("tri_heat_storage"));
        core.setItem(18,stack("component_heat_vent"));
        core.setItem(20,stack("heat_plating"));
        var shortRod=stack("quad_mox_fuel_rod");wear(shortRod,9999);
        core.setItem(45,shortRod);
        core.setItem(46,stack("rsh_condensator"));
        h.runAfterDelay(26,()->{
            int n=wear(core.getItem(0));
            h.assertTrue(n>0&&wear(core.getItem(1))==6*n&&wear(core.getItem(9))==8*n,"24 heat per dual rod, 6+4 vented");
            h.assertTrue(core.heat()==0&&core.targetHeat()==12000&&wear(core.getItem(46))==96,"hull and condensator");
            expect(h,core,45,"depleted_quad_mox_fuel_rod",1);
            h.assertTrue(wear(copy(h,core).getItem(9))==8*n,"preserve heat in component");
            h.succeed();
        });
    }
    static void fluid(GameTestHelper h){
        var center=new BlockPos(5,2,5);
        var core=(Reactor)put(h,5,2,5,"nuclear_reactor");
        for(var dir:Direction.values()){
            BlockPos p=center.relative(dir);put(h,p.getX(),p.getY(),p.getZ(),"reactor_chamber");
        }
        for(var p:BlockPos.betweenClosed(center.offset(-2,-2,-2),center.offset(2,2,2))){
            if(p.distChessboard(center)==2)put(h,p.getX(),p.getY(),p.getZ(),"reactor_vessel");
        }
        put(h,3,2,5,"reactor_redstone_port");
        var port=put(h,7,2,5,"reactor_fluid_port");
        var hatch=put(h,5,2,3,"reactor_access_hatch");
        var cache=BlockCapabilityCache.create(Capabilities.Fluid.BLOCK,h.getLevel(),port.getBlockPos(),Direction.EAST);
        h.assertTrue(cache.getCapability()==null,"unformed shell has no exported tanks");
        h.setBlock(2,2,5,Blocks.REDSTONE_BLOCK);
        core.setItem(0,stack("uranium_fuel_rod"));
        core.setItem(1,stack("heat_vent"));
        core.setItem(Reactor.COLD,Stacks.filled("ic2:coolant",1000));
        h.runAfterDelay(26,()->{
            int n=wear(core.getItem(0));
            h.assertTrue(core.fluidCooled()&&core.columns()==9&&core.enabled()&&n>0,"complete fluid casing and port "+n);
            h.assertTrue(port.fluidEndpoint()==core&&hatch.inventoryEndpoint()==core,"reactor endpoints");
            h.assertTrue(cache.getCapability()!=null&&cache.getCapability().size()==2,"pipe rediscovers both tanks");
            h.assertTrue(core.produced()==0&&core.hu()==160&&core.heat()==0,"liquid mode only produces heat");
            h.assertTrue(core.tank(1).available("ic2:hot_coolant")==8*n&&core.tank(0).amount()==1000-8*n,"coolant balance");
            h.setBlock(6,4,5,Blocks.AIR);
            h.runAfterDelay(25,()->{
                h.assertTrue(!core.fluidCooled()&&port.fluidEndpoint()==null&&cache.getCapability()==null&&!core.enabled(),"open casing disables ports");
                h.succeed();
            });
        });
    }
    static void chamber(GameTestHelper h){
        var level=h.getLevel();var hand=InteractionHand.MAIN_HAND;
        var user=h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var core=put(h,3,2,4,"nuclear_reactor");
        var p=core.getBlockPos();
        user.setPos(p.getX()+3,p.getY(),p.getZ()+.5);
        var part=stack("reactor_chamber",4);
        user.setItemInHand(hand,part);
        var hit=new BlockHitResult(Vec3.atCenterOf(p).add(.5,0,0),Direction.EAST,p,false);
        var ctx=new UseOnContext(user,hand,hit);
        var item=(BlockItem)part.getItem();
        put(h,5,2,4,"nuclear_reactor");
        h.assertTrue(item.getBlock().getStateForPlacement(new BlockPlaceContext(ctx))==null,"prevent shared chamber");
        h.setBlock(5,2,4,Blocks.AIR);
        var action=level.getBlockState(p).useItemOn(part,level,user,hand,hit);
        h.assertTrue(action==net.minecraft.world.InteractionResult.PASS,"do not open reactor while placing chamber");
        h.assertTrue(part.useOn(ctx).consumesAction()&&part.getCount()==3,"place chamber on right click");
        var near=p.east();
        h.assertTrue(level.getBlockEntity(near) instanceof Reactor.Port port&&port.inventoryEndpoint()==core,"linked port");
        level.removeBlock(p,false);
        h.assertTrue(level.isEmptyBlock(near),"orphan chamber detaches with core");
        h.setBlock(3,2,4,Blocks.STONE);
        h.assertTrue(item.getBlock().getStateForPlacement(new BlockPlaceContext(ctx))==null,"reject standalone chamber");
        h.succeed();
    }
    static void lithium(GameTestHelper h){
        var core=(Reactor)put(h,3,2,3,"nuclear_reactor");
        h.setBlock(4,2,3,Blocks.REDSTONE_BLOCK);
        // 35 quad fuel rods are not required. Seed a hot hull via the reactor's saved data.
        var keys=h.getLevel().registryAccess();
        var tag=core.saveCustomOnly(keys);tag.putInt("Heat",3200);
        core.loadCustomOnly(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,keys,tag));
        core.setItem(0,stack("mox_fuel_rod"));
        var lithium=stack("lithium_fuel_rod");wear(lithium,9999);
        core.setItem(1,lithium);
        core.setItem(9,stack("reactor_heat_exchanger"));
        h.runAfterDelay(22,()->{
            expect(h,core,1,"tritium_fuel_rod",1);
            h.assertTrue(core.euPerTick()>10&&core.euPerTick()<12&&wear(core.getItem(9))>=72,"temperature dependent MOX and hull exchanger "+core.euPerTick());
            h.succeed();
        });
    }
}
