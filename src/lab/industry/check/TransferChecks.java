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
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.*;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.fluid.*;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.access.ItemAccess;

final class TransferChecks {
    static void nested(GameTestHelper h) {
        var world=h.getLevel();var m=put(h,1,1,1,"tank");
        var top=Transport.fluids(world,m.getBlockPos(),Direction.UP);
        var bottom=Transport.fluids(world,m.getBlockPos(),Direction.DOWN);
        var cold=Transport.fluid("ic2:coolant");var lava=Transport.fluid("minecraft:lava");
        h.assertTrue(top!=null&&bottom!=null&&top.getCapacityAsInt(0,cold)==24000,"fluid capability not found");
        try(var root=Transaction.openRoot()){
            h.assertTrue(top.insert(cold,8500,root)==8500,"top insert");
            try(var nested=Transaction.open(root)){
                h.assertTrue(bottom.extract(cold,3000,nested)==3000,"bottom extract");
                h.assertTrue(top.getAmountAsInt(0)==5500,"sides must see updates");
            }
            h.assertTrue(bottom.getAmountAsInt(0)==8500,"nested rollback");
            h.assertTrue(top.insert(lava,1,root)==0,"no mixing");
        }
        h.assertTrue(m.tank(0).amount()==0&&top.getResource(0).isEmpty(),"root rollback");
        try(var root=Transaction.openRoot()){
            h.assertTrue(top.insert(lava,30000,root)==24000,"clamped insert");
            root.commit();
        }
        var geo=put(h,3,1,1,"geothermal_generator");
        int moved=Transport.moveFluid(bottom,Transport.fluids(world,geo.getBlockPos(),Direction.DOWN),f->true,9000);
        h.assertTrue(moved==8000&&m.lava()==16000&&geo.lava()==8000,"tank -> generator, capacity limited");
        h.succeed();
    }
    static void cells(GameTestHelper h){
        var stack=stack("fluid_cell");var item=ItemAccess.forStack(stack);
        var handler=item.getCapability(Capabilities.Fluid.ITEM);
        var fluid=Transport.fluid("ic2:distilled_water");
        try(var tx=Transaction.openRoot()){
            h.assertTrue(handler.insert(fluid,750,tx)==750,"partial fill");
            h.assertTrue(handler.getResource(0).equals(fluid),"cell type");
            tx.commit();
        }
        try(var tx=Transaction.openRoot()){
            h.assertTrue(handler.insert(fluid,800,tx)==250,"fill remaining");
        }
        h.assertTrue(handler.getAmountAsInt(0)==750&&Stacks.volume(item.getResource().toStack())==750,"cell rollback");
        h.assertTrue(FluidUtil.getFirstStackContained(item.getResource().toStack()).getAmount()==750,"visible to NeoForge renders");
        try(var tx=Transaction.openRoot()){
            h.assertTrue(handler.extract(fluid,800,tx)==750,"drain to empty");
            tx.commit();
        }
        h.assertTrue(ItemStack.isSameItemSameComponents(item.getResource().toStack(),stack("fluid_cell")),"empty cells must stack");
        h.succeed();
    }
    static void source(GameTestHelper h){
        var world=h.getLevel();
        var pos=h.absolutePos(new BlockPos(4,1,4));
        var container=ItemAccess.forStack(Stacks.filled("ic2:coolant",1000));
        var handler=container.getCapability(Capabilities.Fluid.ITEM);
        var placed=FluidUtil.tryPlaceFluid(handler,null,world,pos,true,null);
        h.assertTrue(placed.getAmount()==1000&&world.getFluidState(pos).isSource()&&handler.getAmountAsInt(0)==0,"place coolant");
        var recovered=FluidUtil.tryPickupFluid(handler,null,world,pos,null);
        h.assertTrue(recovered.getAmount()==1000&&world.getFluidState(pos).isEmpty()&&handler.getAmountAsInt(0)==1000,"pick up coolant");
        for(var spec:FluidCatalog.all()){
            var bucket=FluidCatalog.bucket(spec.id());
            h.assertTrue(Stacks.fluid(bucket).equals(spec.id())&&Stacks.volume(bucket)==1000,"bucket for "+spec.id());
        }
        h.setBlock(3,1,4,Blocks.WATER);
        put(h,4,1,4,"pahoehoe_lava");
        h.assertTrue(world.getBlockState(pos).is(BuiltInRegistries.BLOCK.getValue(Identifier.parse("ic2:basalt"))),"pahoehoe lava meets water");
        h.succeed();
    }
    static void handheld(GameTestHelper h){
        var level=h.getLevel();var hand=net.minecraft.world.InteractionHand.MAIN_HAND;
        var player=LabPlayers.survival(h);
        var pos=h.absolutePos(new BlockPos(4,1,6));
        player.snapTo(pos.getX()+.5,pos.getY()+1.1,pos.getZ()+.5,0,90);
        for(String id:List.of("ic2:coolant","ic2:biogas","minecraft:water","buildcraft:oil")){
            var target=BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id)).orElse(null);
            if(target==null){h.assertTrue(id.equals("buildcraft:oil"),"missing "+id);continue;}
            level.setBlockAndUpdate(pos,target.defaultBlockState());
            player.setItemInHand(hand,new ItemStack(Items.BUCKET));
            var used=player.getItemInHand(hand).use(level,player,hand);
            if(id.startsWith("ic2:")){
                h.assertTrue(!used.consumesAction()&&level.getBlockState(pos).is(target),"bucket protected "+id);
                player.setItemInHand(hand,stack("fluid_cell"));
                var fill=player.getItemInHand(hand).use(level,player,hand);
                var held=player.getItemInHand(hand);
                h.assertTrue(fill.consumesAction()&&level.getBlockState(pos).isAir()&&Stacks.fluid(held).equals(id)&&Stacks.volume(held)==1000,"cell pickup "+id+" "+held+" "+fill);
            }else h.assertTrue(used.consumesAction()&&level.getBlockState(pos).isAir(),"normal bucket "+id+" "+used);
        }
        h.succeed();
    }
    static void slots(GameTestHelper h){
        var m=put(h,3,1,1,"macerator");
        var top=Transport.items(h.getLevel(),m.getBlockPos(),Direction.UP);
        h.assertTrue(top!=null,"machine item capability");
        var input=ItemResource.of(Items.RAW_IRON);
        try(var root=Transaction.openRoot()){
            h.assertTrue(top.insert(input,12,root)==12,"insert raw ore");
            h.assertTrue(top.extract(input,1,root)==0,"cannot take input");
        }
        h.assertTrue(m.getItem(INPUT).isEmpty(),"input rollback");
        var box=put(h,3,1,2,"wooden_storage_box");
        box.setItem(0,new ItemStack(Items.RAW_IRON,20));
        int moved=Transport.moveItems(Transport.items(h.getLevel(),box.getBlockPos(),Direction.NORTH),top,s->true,9);
        h.assertTrue(moved==9&&m.getItem(INPUT).getCount()==9&&box.getItem(0).getCount()==11,"transfer atomicity");
        var coil=put(h,7,1,7,"electric_heat_generator");
        var parts=Transport.items(h.getLevel(),coil.getBlockPos(),Direction.NORTH);
        try(var tx=Transaction.openRoot()){
            h.assertTrue(parts.insert(ItemResource.of(ic("coil")),11,tx)==10,"one coil per slot");tx.commit();
        }
        expect(h,coil,9,"coil",1);
        h.succeed();
    }
}
