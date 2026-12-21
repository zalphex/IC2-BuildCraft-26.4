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

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.*;

final class BookChecks {
    static boolean award(ServerPlayer user,String name){
        var a=user.level().getServer().getAdvancements().get(BuildCraft.key(name));
        return a!=null&&user.getAdvancements().getOrStartProgress(a).isDone();
    }
    static void book(GameTestHelper h){
        var world=h.getLevel();var batches=Manual.pages(world);
        h.assertTrue(batches.size()>=17&&batches.getFirst().first(),"crafting display batches");
        long count=batches.stream().mapToInt(b->b.entries().size()).sum();
        var context=net.minecraft.world.item.crafting.display.SlotDisplayContext.fromLevel(world);
        var results=batches.stream().flatMap(b->b.entries().stream()).map(d->Stacks.id(d.result().resolveForFirstStack(context))).collect(java.util.stream.Collectors.toSet());
        h.assertTrue(results.contains("minecraft:copper_ingot")&&results.contains("minecraft:stone_brick_stairs")&&
            results.contains(IC2Profile.classic()?"ic2:empty_cell":"ic2:copper_plate")&&!results.contains("ic2:copper_ingot"),"catalog entries outside of the BuildCraft domain");
        h.assertTrue(count>=2500&&batches.stream().noneMatch(b->b.entries().size()>64),"display count "+count);
        h.assertTrue(Manual.pages(world)==batches&&BuildCraft.rows("guide").size()==110,"server caching and article count");
        var book=bs("guide",2);Stacks.update(book,t->t.putString("BookName","buildcraftlib:meta"));
        var result=book.getItem().getCraftingRemainder(book);
        h.assertTrue(result!=null&&result.count()==1&&Stacks.data(result).getStringOr("BookName","").equals("buildcraftlib:meta"),"guide retained on craft");
        h.assertTrue(world.getServer().getAdvancements().getAllAdvancements().stream().filter(a->a.id().getNamespace().equals("buildcraft")&&!a.id().getPath().startsWith("recipes/")).count()==48,"complete public advancement graph");
        h.succeed();
    }
    static void visibility(GameTestHelper h){
        var laser=(FactoryLaser)bc(h,2,2,5,"laser",Direction.EAST);
        var center=laser.getBlockPos();
        var seen=new HashMap<BlockPos,Boolean>();
        laser.trace(seen::put);
        h.assertTrue(seen.size()==286&&seen.get(center.east(6))&&!seen.containsKey(center.east(7))&&
            seen.containsKey(center.east(6).south(5).above(5))&&!seen.containsKey(center.east(6).south(6)),"cone perimeter");
        h.setBlock(5,2,5,Blocks.STONE);seen.clear();laser.trace(seen::put);
        h.assertTrue(seen.get(center.east(3))&&!seen.get(center.east(4))&&!seen.get(center.east(6)),"first obstruction visible");
        h.setBlock(5,2,5,Blocks.AIR);
        var q=(Quarry)bc(h,5,1,1,"quarry",Direction.NORTH);
        h.runAfterDelay(3,()->{
            var expected=new HashSet<Long>();
            expected.add(net.minecraft.world.level.ChunkPos.pack(q.getBlockPos()));
            for(int i=0;i<8;i++)expected.add(net.minecraft.world.level.ChunkPos.pack(q.frame().corner(i)));
            var actual=q.areaChunks();
            h.assertTrue(expected.size()==actual.size()&&actual.stream().allMatch(c->expected.contains(c.pack())),"frame and base tickets");
            h.succeed();
        });
    }
    static void awards(GameTestHelper h){
        var user=LabPlayers.survival(h);var hand=InteractionHand.MAIN_HAND;
        var pipe=(Duct)bc(h,3,2,3,"stone_transport_pipe");
        pipe.placed(user,bs("stone_transport_pipe"));
        h.assertTrue(award(user,"pipe_dream")&&!award(user,"pipe_logic"),"first pipe");
        var pos=pipe.getBlockPos();var hit=new BlockHitResult(Vec3.atCenterOf(pos).relative(Direction.EAST,.45),Direction.EAST,pos,false);
        user.setItemInHand(hand,bs("gold_and_quartz_gate"));
        h.assertTrue(Mounts.interact(pipe,user,hand,hit).consumesAction()&&award(user,"pipe_logic")&&award(user,"extended_logic"),"gate parameters award");
        var tank=(Tank)bc(h,4,2,3,"tank");
        user.setItemInHand(hand,new ItemStack(Items.WATER_BUCKET));
        h.assertTrue(tank.interactFluid(user,hand,user.getItemInHand(hand),Direction.UP)&&award(user,"fluid_storage"),"tank award");
        user.setItemInHand(hand,bs("debugger"));h.assertTrue(Debugger.allowed(user),"holds debugger");
        user.setReducedDebugInfo(true);h.assertTrue(!Debugger.allowed(user),"restricted debug");
        user.setReducedDebugInfo(false);
        var lines=Debugger.read(tank,Direction.UP);
        h.assertTrue(lines.stream().anyMatch(l->l.contains("1000 / 16000")),"server tank readout");
        h.succeed();
    }
}
