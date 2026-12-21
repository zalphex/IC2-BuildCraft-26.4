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

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;
import net.neoforged.neoforge.transfer.transaction.Transaction;

final class ClassicDevices {
    static void foam(GameTestHelper h){
        var batch=Craft.craft(h.getLevel(),3,1,List.of(stack("pellet"),stack("foam_sprayer"),stack("pellet")),null);
        h.assertTrue(batch!=null&&ClassicFoam.contents(batch.result())==200,"gradual recipe adds two pellets");
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        var hand=InteractionHand.MAIN_HAND;
        p.setItemInHand(hand,batch.result());var held=p.getItemInHand(hand);
        var pack=stack("cf_pack");ClassicFoam.store(pack,1);p.setItemSlot(EquipmentSlot.CHEST,pack);
        var pos=new BlockPos(4,2,4);h.setBlock(pos,Blocks.STONE);
        var hit=h.absolutePos(pos);
        var context=new UseOnContext(p,hand,new BlockHitResult(Vec3.atCenterOf(hit),Direction.UP,hit,false));
        h.assertTrue(held.useOn(context).consumesAction()&&ClassicFoam.contents(pack)==0&&ClassicFoam.contents(held)==200,"pack used first");
        long count=BlockPos.betweenClosedStream(hit.offset(-4,-2,-4),hit.offset(5,3,5))
            .filter(b->h.getLevel().getBlockState(b).getBlock().asItem()==ic("foam")).count();
        h.assertTrue(count==13,"one spray makes thirteen, got "+count);
        var next=new BlockPos(8,2,8);h.setBlock(next,Blocks.STONE);var there=h.absolutePos(next);
        var second=new UseOnContext(p,hand,new BlockHitResult(Vec3.atCenterOf(there),Direction.UP,there,false));
        h.assertTrue(held.useOn(second).consumesAction()&&ClassicFoam.contents(held)==100,"one pellet spent");
        h.succeed();
    }
    static void mass(GameTestHelper h){
        var direct=put(h,1,1,2,"mass_fabricator");direct.putEnergy(1000000);
        var boosted=(Fabricator)put(h,6,1,2,"mass_fabricator");
        boosted.setItem(INPUT,stack("scrap"));boosted.putEnergy(100);
        h.runAfterDelay(3,()->{
            expect(h,direct,OUT,"matter",1);
            h.assertTrue(direct.energy()==0&&boosted.scrap()==5000,"plain production, one amplifier loaded");
            h.setBlock(7,1,2,Blocks.REDSTONE_BLOCK);
            boosted.putEnergy(2500);
        });
        h.runAfterDelay(8,()->{
            h.assertTrue(boosted.energy()==2600&&boosted.scrap()==5000,"inhibited amplifier");
            h.setBlock(7,1,2,Blocks.AIR);
        });
        h.runAfterDelay(12,()->{
            h.assertTrue(boosted.energy()==15100&&boosted.scrap()==2500,"five bonus EU per incoming EU, got "+boosted.energy());
            var clone=(Fabricator)copy(h,boosted);
            h.assertTrue(clone.energy()==15100&&clone.scrap()==2500&&clone.panel(null).equals("ic2:classic_mass_fabricator"),"saved");
            h.succeed();
        });
    }
    static void isotopes(GameTestHelper h){
        var charge=(Explosives)put(h,9,2,9,"nuke");
        h.assertTrue(charge.strength()==35&&charge.gameRadius()==1&&charge.endpoint()==null,"Classic explosive block");
        var core=(Reactor)put(h,3,2,3,"nuclear_reactor");
        h.setBlock(4,2,3,Blocks.REDSTONE_BLOCK);
        var rod=stack("depleted_isotope_fuel_rod");ComponentItem.wear(rod,9999);
        h.assertTrue(core.canPlaceItem(1,rod)&&core.canTakeItemThroughFace(1,rod,Direction.DOWN)&&core.slotLimit(1)==1,"bidirectional isotope slot (InvSlotReactor.IO)");
        core.setItem(0,stack("uranium_fuel_rod"));core.setItem(1,rod);
        var bottom=Transport.items(h.getLevel(),core.getBlockPos(),Direction.DOWN);
        try(var tx=Transaction.openRoot()){
            var resource=net.neoforged.neoforge.transfer.item.ItemResource.of(rod);
            h.assertTrue(bottom.extract(resource,1,tx)==1&&core.getItem(1).isEmpty(),"extract active isotope for inspection");
        }
        h.assertTrue(ComponentItem.wear(core.getItem(1))==9999,"inspection restores the exact isotope");
        core.setItem(36,stack("heatpack"));core.setItem(37,stack("tri_heat_storage"));
        h.runAfterDelay(42,()->{
            expect(h,core,1,"re_enriched_uranium",1);
            h.assertTrue(core.canTakeItemThroughFace(1,core.getItem(1),Direction.DOWN),"converted product can leave");
            int cycles=ComponentItem.wear(core.getItem(0));
            h.assertTrue(cycles>=2&&ComponentItem.wear(core.getItem(37))==cycles,"one heat per chamber pass for heatpack");
            h.succeed();
        });
    }
    static void cells(GameTestHelper h){
        var bag=new SimpleContainer(stack("empty_cell"),stack("hydration_cell"));
        var base=VanillaContainerWrapper.ofUncached(bag);
        var access=ItemAccess.forHandlerIndexStrict(base,0);
        h.assertTrue(ItemAccess.forHandlerIndexStrict(base,1).getCapability(Capabilities.Fluid.ITEM)==null,"no agricultural tank");
        for(String name:List.of("minecraft:water","minecraft:lava","ic2:air")){
            var port=access.getCapability(Capabilities.Fluid.ITEM);var liquid=Transport.fluid(name);
            h.assertTrue(port!=null&&port.size()==1,"legacy cell exposes one fluid");
            try(var tx=Transaction.openRoot()){
                h.assertTrue(port.insert(0,Transport.fluid("ic2:coolant"),1000,tx)==0,"coolant refused");
                h.assertTrue(port.insert(0,liquid,999,tx)==0,"no incomplete cells");
                h.assertTrue(port.insert(0,liquid,2000,tx)==1000,"one bucket in");
            }
            h.assertTrue(bag.getItem(0).is(ic("empty_cell")),"rollback");
            try(var tx=Transaction.openRoot()){
                h.assertTrue(port.insert(0,liquid,1000,tx)==1000,"filled");tx.commit();
            }
            h.assertTrue(volume(bag.getItem(0))==1000&&fluid(bag.getItem(0)).equals(name),"correct cell variant "+name);
            var full=access.getCapability(Capabilities.Fluid.ITEM);
            try(var tx=Transaction.openRoot()){
                h.assertTrue(full.extract(0,liquid,999,tx)==0&&full.extract(0,liquid,1000,tx)==1000,"whole bucket returned");tx.commit();
            }
            h.assertTrue(bag.getItem(0).is(ic("empty_cell")),"shell returned");
        }
        h.succeed();
    }
    static void farm(GameTestHelper h){
        var farmer=put(h,5,2,5,"cropmatron");
        h.assertTrue(farmer.tanks().isEmpty()&&farmer.energyCapacity()==1000&&farmer.getSlotsForFace(Direction.EAST).length==9,"classic inventory");
        var first=CropChecks.place(h,2,1,1);
        var end=CropChecks.place(h,10,1,1);
        var next=CropChecks.place(h,0,1,2);
        farmer.setItem(20,stack("fertilizer",3));
        farmer.setItem(23,stack("hydration_cell"));
        farmer.setItem(26,stack("weed_ex_cell"));
        farmer.putEnergy(100);
        h.runAfterDelay(12,()->{
            for(var c:List.of(first,end,next)){
                h.assertTrue(c.nutrition()>=89&&c.water()>=179&&c.weedEx()>=49,
                    "fertilizer, hydration and weed control "+c.getBlockPos()+" "+c.nutrition()+"/"+c.water()+"/"+c.weedEx());
            }
            h.assertTrue(farmer.energy()==0&&farmer.getItem(18).isEmpty(),"three stages cost 90 plus 10 visits, left "+farmer.energy());
            for(int i:new int[]{21,24}){
                var s=farmer.getItem(i);
                h.assertTrue(s.getItem() instanceof ClassicCell c&&c.remaining(s)==(i==21?9460:61),"dose "+i+" "+s);
            }
            h.succeed();
        });
    }
    static void electrolysis(GameTestHelper h){
        var stores=new IndustrialMachine[3];var cells=new IndustrialMachine[3];
        for(int i=0;i<3;i++){
            var box=stores[i]=put(h,2,2,2+i*3,List.of("batbox","mfe","mfsu").get(i),Direction.NORTH);
            var cell=cells[i]=put(h,3,2,2+i*3,"electrolyzer");
            h.assertTrue(cell.tanks().isEmpty()&&cell.energyCapacity()==20000&&cell.tier()==0&&!cell.hasDischarge(),"isolated cell buffer");
            cell.setItem(INPUT,stack("water_cell"));box.putEnergy(box.energyCapacity());
            h.assertTrue(cell.canTakeItemThroughFace(INPUT,cell.getItem(INPUT),Direction.UP)
                &&!cell.canTakeItemThroughFace(INPUT,cell.getItem(INPUT),Direction.DOWN)
                &&cell.canPlaceItemThroughFace(SECOND,stack("electrolyzed_water_cell"),Direction.DOWN),"water above and electrolyzed below");
        }
        h.runAfterDelay(25,()->{
            for(int i=0;i<3;i++){
                var b=stores[i];var c=cells[i];
                int rate=2<<(i*2);
                h.assertTrue(c.energy()>=8*rate&&c.energy()<=26*rate&&c.energy()%rate==0&&b.energyCapacity()-b.energy()==c.energy(),"conversion rate tier "+i+" "+c.energy());
                b.takeEnergy(Integer.MAX_VALUE);c.takeEnergy(Integer.MAX_VALUE);
                b.putEnergy(b.energyCapacity()*7/10);c.putEnergy(20000-rate);
            }
        });
        h.runAfterDelay(32,()->{
            for(int i=0;i<3;i++){
                var b=stores[i];var c=cells[i];
                expect(h,c,SECOND,"electrolyzed_water_cell",1);
                h.assertTrue(c.energy()==0&&c.getItem(INPUT).isEmpty()&&b.energy()==b.energyCapacity()*7/10-(2<<(i*2)),"charged exactly at 70%");
                b.takeEnergy(Integer.MAX_VALUE);b.putEnergy(b.energyCapacity()*3/10);
            }
        });
        h.runAfterDelay(50,()->{
            for(int i=0;i<3;i++){
                var b=stores[i];var c=cells[i];
                expect(h,c,INPUT,"water_cell",1);
                h.assertTrue(c.getItem(SECOND).isEmpty()&&b.energy()==b.energyCapacity()*3/10+(2<<(i*2))
                    &&b.energy()+c.energy()-b.energyCapacity()*3/10==14000+i*2000,"released at 30%, tier "+i+" "+b.energy()+"+"+c.energy());
            }
            h.succeed();
        });
    }
    static void stock(GameTestHelper h){
        var food=put(h,2,1,2,"canner");var cf=put(h,5,1,2,"canner");
        food.setItem(INPUT,stack("tin_can",7));food.setItem(SECOND,new ItemStack(Items.BREAD,2));food.putEnergy(600);
        cf.setItem(INPUT,stack("cf_pack"));cf.setItem(SECOND,stack("pellet",3));cf.putEnergy(600);
        h.runAfterDelay(260,()->{
            expect(h,food,OUT,"filled_tin_can",5);expect(h,food,INPUT,"tin_can",2);expect(h,food,SECOND,"minecraft:bread",1);
            h.assertTrue(food.energy()==350&&food.tanks().isEmpty()&&food.energyCapacity()==600,"food charge");
            expect(h,cf,OUT,"cf_pack",1);
            h.assertTrue(ClassicFoam.contents(cf.getItem(OUT))==6&&cf.energy()==450&&cf.getItem(SECOND).isEmpty(),"six available sprays");
            h.succeed();
        });
    }
    static void fuel(GameTestHelper h){
        var can=put(h,2,1,2,"canner");var jet=put(h,5,1,2,"canner");
        can.setItem(INPUT,stack("empty_fuel_can"));can.setItem(SECOND,stack("coalfuel_cell",3));can.putEnergy(600);
        jet.setItem(INPUT,stack("jetpack"));jet.setItem(SECOND,stack("biofuel_cell",6));jet.putEnergy(600);
        h.runAfterDelay(335,()->{
            h.assertTrue(can.energy()==300&&can.progress()==300&&can.getItem(OUT).isEmpty(),"paused at third dose");
            var snapshot=copy(h,can);
            h.assertTrue(snapshot.progress()==300&&snapshot.saveCustomOnly(h.getLevel().registryAccess()).getIntOr("Aux",-1)==7644,"saved mixture");
            can.setItem(SECOND,new ItemStack(Items.REDSTONE,3));
        });
        h.runAfterDelay(639,()->{
            expect(h,can,OUT,"filled_fuel_can",1);expect(h,jet,OUT,"jetpack",1);
            int quality=2548*3;for(int n=0;n<3;n++)quality+=quality/5;
            h.assertTrue(can.burnValue(can.getItem(OUT))==2*quality&&can.energy()==0,"coal plus three redstone doses");
            h.assertTrue(volume(jet.getItem(OUT))==5208&&jet.energy()==0,"six biofuel cells");
            h.succeed();
        });
    }
}
