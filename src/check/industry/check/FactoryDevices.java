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
import static industry.buildcraft.Station.MJ;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.InteractionHand;

final class FactoryDevices {
    static Exchanger[] build(GameTestHelper h,int z,int length){
        var line=new Exchanger[length];
        for(int i=0;i<length;i++)line[i]=(Exchanger)bc(h,8-i,2,z,"heat_exchanger",Direction.NORTH);
        return line;
    }
    static void exchange(GameTestHelper h){
        var lines=List.of(build(h,2,3),build(h,4,4),build(h,6,5));
        h.runAfterDelay(3,()->{
            for(var line:lines){
                var start=line[0];var end=line[line.length-1];
                h.assertTrue(start.role()==0&&end.role()==2&&start.length()==line.length&&line[1].fluidHandler(Direction.DOWN)==null,"assembly shape");
                h.assertTrue(start.input()==Direction.DOWN&&start.output()==Direction.EAST&&end.input()==Direction.WEST&&end.output()==Direction.UP,"exchanger connections");
                h.assertTrue(start.tank(0).fill("buildcraft:oil",2000,true)==2000&&end.tank(0).fill("buildcraft:fuel_light_heat_2",2000,true)==2000,"input filters");
            }
            h.runAfterDelay(115,()->{
                for(var line:lines)h.assertTrue(line[0].tank(0).amount()==2000&&line[0].process()==Exchanger.Process.PREPARING,"premature");
                h.runAfterDelay(15,()->{
                    var a=lines.getFirst()[0];int q=a.tank(1).amount();
                    h.assertTrue(q>=40&&q<=60,"120 tick start, received "+q);
                    int n=q;
                    for(var line:lines){
                        var start=line[0];var end=line[line.length-1];
                        h.assertTrue(start.tank(0).amount()==2000-n&&start.tank(1).available("buildcraft:fuel_light_heat_1")==n&&
                            end.tank(1).available("buildcraft:oil_heat_1")==n,"rate "+n+" got "+start.tank(1).amount());
                        n*=2;
                    }
                    h.succeed();
                });
            });
        });
    }
    static void reverse(GameTestHelper h){
        var line=build(h,5,3);
        h.runAfterDelay(3,()->{
            var start=line[0];var end=line[2];
            start.tank(0).fill("buildcraft:oil",101,true);end.tank(0).fill("minecraft:lava",77,true);
            line[1].wrench(null,null);
            h.assertTrue(end.start()&&start.role()==2&&line[1].facing()==Direction.SOUTH,"wrench reverse");
            h.assertTrue(end.tank(0).available("buildcraft:oil")==101&&start.tank(0).available("minecraft:lava")==77,"tank reversal");
            var tower=(Tank)bc(h,8,3,5,"tank");
            h.runAfterDelay(155,()->{
                h.assertTrue(tower.tank(0).available("buildcraft:oil_heat_1")==77&&end.tank(0).amount()==24&&start.tank(0).amount()==0,"lava spent and product routed");
                h.getLevel().removeBlock(line[1].getBlockPos(),false);
                h.runAfterDelay(4,()->{
                    h.assertTrue(!start.endpointSection()&&!end.endpointSection()&&end.tank(0).amount()==0,"disassembled");h.succeed();
                });
            });
        });
    }
    static void shard(GameTestHelper h){
        var tank=(Tank)bc(h,4,2,3,"tank");tank.tank(0).fill("buildcraft:oil",1001,true);
        var drops=Mining.drops(h.getLevel(),tank.getBlockPos(),tank.getBlockState(),new ItemStack(Items.IRON_PICKAXE));
        var shards=drops.stream().filter(s->s.getItem() instanceof Shard).toList();
        h.assertTrue(shards.size()==3&&shards.stream().mapToInt(Shard::volume).sum()==1001,"fragments "+drops);
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        p.setItemInHand(InteractionHand.MAIN_HAND,shards.getFirst());
        var access=ItemAccess.forPlayerInteraction(p,InteractionHand.MAIN_HAND);
        var f=access.getCapability(Capabilities.Fluid.ITEM);
        var oil=Transport.fluid("buildcraft:oil");
        try(var tx=Transaction.open(null)){
            h.assertTrue(f.extract(0,oil,111,tx)==111&&f.insert(0,oil,1,tx)==0,"shard capability");
        }
        h.assertTrue(Shard.volume(p.getMainHandItem())==500,"rollback shard");
        try(var tx=Transaction.open(null)){f.extract(0,oil,111,tx);tx.commit();}
        h.assertTrue(Shard.volume(p.getMainHandItem())==389,"partial shard");
        try(var tx=Transaction.open(null)){h.assertTrue(f.extract(0,oil,500,tx)==389,"last shard");tx.commit();}
        h.assertTrue(p.getMainHandItem().isEmpty(),"empty shard did not disappear");h.succeed();
    }
    private static void classicBench(GameTestHelper h){
        var b=(AutoBench)bc(h,4,2,5,"autoworkbench");
        b.template(2,stack("tin_ingot"));b.template(5,stack("forge_hammer"));
        h.setBlock(3,2,5,Blocks.CHEST);
        h.runAfterDelay(3,()->{
            h.assertTrue(b.filter(0).isEmpty(),"Experimental hammer recipe unavailable in Classic");
            b.template(2,stack("empty_cell"));b.template(5,new ItemStack(Items.WATER_BUCKET));
        });
        h.runAfterDelay(6,()->{
            h.assertTrue(b.filter(0).is(ic("empty_cell"))&&b.filter(1).is(Items.WATER_BUCKET)&&b.filter(8).is(Items.WATER_BUCKET),"Classic slot allocation");
            b.setItem(0,stack("empty_cell"));b.setItem(1,new ItemStack(Items.WATER_BUCKET));
        });
        h.runAfterDelay(200,()->h.assertTrue(b.getItem(9).isEmpty()&&b.micro()>38*MJ,"Classic passive wait"));
        h.runAfterDelay(214,()->{
            expect(h,b,9,"water_cell",1);
            var chest=h.getBlockEntity(new BlockPos(3,2,5),ChestBlockEntity.class);
            h.assertTrue(chest.countItem(Items.BUCKET)==1,"empty bucket");
            h.succeed();
        });
    }
    static void bench(GameTestHelper h){
        if(IC2Profile.classic()){classicBench(h);return;}
        var b=(AutoBench)bc(h,4,2,5,"autoworkbench");
        b.template(2,stack("tin_ingot"));b.template(5,stack("forge_hammer"));
        h.setBlock(3,2,5,Blocks.CHEST);
        h.runAfterDelay(3,()->{
            h.assertTrue(b.filter(0).is(ic("tin_ingot"))&&b.filter(1).is(ic("forge_hammer"))&&b.filter(8).is(ic("forge_hammer")),"slot allocation");
            b.setItem(0,stack("tin_ingot"));b.setItem(1,stack("forge_hammer"));
            h.runAfterDelay(194,()->{
                h.assertTrue(b.getItem(9).isEmpty()&&b.micro()>38*MJ,"passive wait");
                h.runAfterDelay(12,()->{
                    expect(h,b,9,"tin_plate",1);
                    var chest=h.getBlockEntity(new BlockPos(3,2,5),ChestBlockEntity.class);
                    h.assertTrue(chest.getItem(0).is(ic("forge_hammer"))&&chest.getItem(0).getDamageValue()==1,"damaged hammer "+chest.getItem(0));h.succeed();
                });
            });
        });
    }
    static void redstone(GameTestHelper h){
        var b=(AutoBench)bc(h,5,2,5,"autoworkbench");
        b.template(0,new ItemStack(Items.OAK_LOG));b.setItem(0,new ItemStack(Items.OAK_LOG,2));
        var e=EngineChecks.engine(h,4,5,"redstone");
        h.runAfterDelay(75,()->{
            h.assertTrue(b.micro()>15*MJ&&e.pumping(),"first redstone pulse "+b.micro());
            h.runAfterDelay(120,()->{
                h.assertTrue(b.getItem(9).is(Items.OAK_PLANKS)&&b.getItem(9).getCount()==4,"didn't accelerate "+b.micro());h.succeed();
            });
        });
    }
    static void buffer(GameTestHelper h){
        var b=(AutoBench.Buffer)bc(h,4,2,5,"filtered_buffer");
        var cap=b.itemHandler(Direction.DOWN);
        var s=stack("tin_plate",64);
        h.assertTrue(Transport.insert(cap,s,64,false)==0,"empty filter");
        b.template(7,s);
        h.assertTrue(Transport.insert(cap,s,64,false)==64&&b.getItem(7).getCount()==64,"matching filter");
        var copy=restore(h,b);h.assertTrue(copy.ghost(7).getCount()==1,"ghost filter persisted");
        h.succeed();
    }
    static void chute(GameTestHelper h){
        var c=(Chute)bc(h,5,2,5,"chute",Direction.UP);var p=c.getBlockPos();
        h.setBlock(4,2,5,Blocks.CHEST);
        var e=new ItemEntity(h.getLevel(),p.getX()+.5,p.getY()+1.03,p.getZ()+.5,new ItemStack(Items.STICK,4),0,0,0);
        h.getLevel().addFreshEntity(e);
        h.runAfterDelay(105,()->{
            var chest=h.getBlockEntity(new BlockPos(4,2,5),ChestBlockEntity.class);
            h.assertTrue(chest.getItem(0).getCount()==3&&e.getItem().getCount()==1,"passive chute "+chest.getItem(0));
            c.accept(100000,false);
            h.runAfterDelay(3,()->{
                h.assertTrue(chest.getItem(0).getCount()==4,"chute powered intake");h.succeed();
            });
        });
    }
    static void gate(GameTestHelper h){
        var g=(FloodGate)bc(h,4,3,4,"flood_gate");
        for(var d:Direction.values())if(!d.getAxis().isVertical())g.toggle(d);
        g.tank(0).fill("buildcraft:oil",1000,true);
        h.runAfterDelay(38,()->{
            h.assertTrue(g.tank(0).amount()==0&&h.getLevel().getFluidState(g.getBlockPos().below()).is(Transport.fluid("buildcraft:oil").getFluid()),"floodgate targeting");h.succeed();
        });
    }
}
