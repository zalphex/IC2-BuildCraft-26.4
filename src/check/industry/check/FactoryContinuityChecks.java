package industry.check;

import industry.buildcraft.*;
import industry.ic2.Transport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import static industry.buildcraft.Station.MJ;
import static industry.check.FactoryChecks.*;

final class FactoryContinuityChecks {
    static void chutes(GameTestHelper h){
        var left=(Chute)bc(h,3,2,5,"chute",Direction.UP);
        var right=(Chute)bc(h,7,2,5,"chute",Direction.UP);
        var a=(ItemDuct)bc(h,4,2,5,"stone_transport_pipe");
        var b=(ItemDuct)bc(h,6,2,5,"stone_transport_pipe");
        h.setBlock(5,2,5,Blocks.CHEST);
        h.setBlock(3,3,5,Blocks.CHEST);
        h.setBlock(3,1,5,Blocks.CHEST);
        var center=h.getBlockEntity(new BlockPos(5,2,5),ChestBlockEntity.class);
        var below=h.getBlockEntity(new BlockPos(3,1,5),ChestBlockEntity.class);
        var above=h.getBlockEntity(new BlockPos(3,3,5),ChestBlockEntity.class);
        h.runAfterDelay(6,()->{
            h.assertTrue(left.outlet(Direction.EAST)&&right.outlet(Direction.WEST)&&
                left.outlet(Direction.DOWN)&&!left.outlet(Direction.UP),"chute outlet topology");
            left.setItem(0,new ItemStack(Items.COPPER_INGOT,12));
            right.setItem(0,new ItemStack(Items.IRON_INGOT,6));
            h.runAfterDelay(11,()->{
                h.assertTrue(left.isEmpty()&&right.isEmpty()&&above.isEmpty(),"front must never be an output");
                h.assertTrue(a.amount()==6&&b.amount()==6&&below.countItem(Items.COPPER_INGOT)==6,"one per recipient per tick");
            });
            h.runAfterDelay(190,()->{
                h.assertTrue(center.countItem(Items.COPPER_INGOT)==6&&center.countItem(Items.IRON_INGOT)==6
                    &&a.amount()==0&&b.amount()==0,"parallel chute deliveries");
                h.assertTrue(b.fittings().attach(Direction.EAST,bs("pipe_plug")),"plug");
                h.runAfterDelay(5,()->{
                    h.assertTrue(!right.outlet(Direction.WEST)&&left.outlet(Direction.EAST),"stale blocked pipe outlet");
                    h.succeed();
                });
            });
        });
    }
    static void mounts(GameTestHelper h){
        var world=h.getLevel();var p=h.absolutePos(new BlockPos(4,3,4));
        for(var name:new String[]{"redstone_engine","stirling_engine","combustion_engine","creative_engine","rf_engine","mj_dynamo"}){
            for(var output:Direction.values()){
                var engine=BuildCraft.block(name).defaultBlockState().setValue(BlockStateProperties.FACING,output);
                for(var face:Direction.values()){
                    h.assertTrue(engine.isFaceSturdy(world,p,face)==(face==output.getOpposite()),name+" piston "+output+" mount "+face);
                }
            }
        }
        h.succeed();
    }
    static void retired(GameTestHelper h){
        var line=FactoryDevices.build(h,4,3);
        h.runAfterDelay(3,()->{
            var input=line[2].tank(0);
            h.assertTrue(!input.accepts("minecraft:water"),"water is not a cooling input");
            // Simulate reopening the world after an added cooling recipe was removed.
            var out=TagValueOutput.createWithoutContext(ProblemReporter.DISCARDING);
            var contents=out.child(input.name);
            contents.putString("type","minecraft:water");contents.putInt("quantity",483);
            input.load(TagValueInput.create(ProblemReporter.DISCARDING,h.getLevel().registryAccess(),out.buildResult()));
            line[0].tank(0).fill("buildcraft:oil",700,true);
            h.assertTrue(line[1].wrench(null,null),"reverse");
            h.assertTrue(line[0].water()==483&&line[2].tank(0).available("buildcraft:oil")==700,"liquid survived reversal");
            var port=line[0].fluidHandler(line[0].input());
            try(var tx=Transaction.open(null)){
                var water=Transport.fluid("minecraft:water");
                h.assertTrue(port.insert(0,water,1,tx)==0,"retired input accepted");
                h.assertTrue(port.extract(0,water,483,tx)==483,"retired input trapped");
                tx.commit();
            }
            h.assertTrue(line[0].water()==0,"water still present");
            h.succeed();
        });
    }
    private static void basin(GameTestHelper h){
        for(int x=3;x<=6;x++)for(int z=3;z<=6;z++){
            h.setBlock(x,0,z,Blocks.STONE);
            if(x==3||z==3||x==6||z==6)h.setBlock(x,1,z,Blocks.GLASS);
        }
    }
    static void pool(GameTestHelper h){
        basin(h);
        for(int x=4;x<=5;x++)for(int z=4;z<=5;z++)h.setBlock(x,1,z,Blocks.WATER);
        var pump=(Bore)bc(h,4,4,4,"pump");pump.accept(10*MJ,false);
        h.runAfterDelay(5,()->{
            h.assertTrue(pump.infinite()&&pump.water()==1000,"initial pool");
            h.setBlock(4,1,5,Blocks.GLASS);h.setBlock(5,1,4,Blocks.GLASS);
            pump.accept(20*MJ,false);
            h.runAfterDelay(5,()->{
                h.assertTrue(!pump.infinite()&&pump.water()==2000&&pump.micro()==10*MJ,"isolated source treated as renewable");
                h.assertTrue(h.getBlockState(new BlockPos(4,1,4)).isAir(),"last source not consumed");
                h.succeed();
            });
        });
    }
    static void accounting(GameTestHelper h){
        basin(h);
        var spring=(OilSpring)bc(h,4,0,4,"oil_spring");spring.sources(1);
        h.setBlock(4,1,4,BuildCraft.block("oil"));
        h.setBlock(4,1,5,Blocks.GLASS);h.setBlock(5,1,4,Blocks.GLASS);
        var owner=h.makeMockPlayer(GameType.SURVIVAL);
        var pump=(Bore)bc(h,4,4,4,"pump");
        pump.placed(owner,ItemStack.EMPTY);
        var reg=h.getLevel().registryAccess();var saved=pump.saveCustomOnly(reg);
        saved.store("Spring",BlockPos.CODEC,spring.getBlockPos());
        pump.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,reg,saved));
        pump.accept(10*MJ,false);
        h.runAfterDelay(7,()->{
            var id=owner.getUUID();
            long first=spring.lastPumpTick(id);
            h.assertTrue(first>=0&&spring.pumped(id)==1,"initial pump statistics");
            h.setBlock(4,1,4,BuildCraft.block("oil"));pump.neighbor(null);pump.accept(10*MJ,false);
            h.runAfterDelay(7,()->{
                var copy=(OilSpring)restore(h,spring);
                h.assertTrue(copy.pumped(id)==2&&copy.lastPumpTick(id)>first,"replenished oil or timestamp lost");
                var lines=Debugger.read(spring,Direction.UP,owner);
                h.assertTrue(lines.stream().anyMatch(l->l.startsWith("pumped = 2")),"missing per-player statistics");
                h.assertTrue(lines.stream().noneMatch(l->l.contains(id.toString())),"raw identity exposed");
                h.succeed();
            });
        });
    }
}
