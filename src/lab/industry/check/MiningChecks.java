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
final class MiningChecks {
    static void electrolysis(GameTestHelper h){
        var m=put(h,4,2,4,"electrolyzer");
        var top=put(h,4,3,4,"tank");var bottom=put(h,4,1,4,"tank");
        m.putEnergy(6400);m.tank(0).fill("minecraft:water",40,true);
        top.tank(0).fill("ic2:oxygen",23990,true);
        h.runAfterDelay(5,()->{
            h.assertTrue(m.energy()==6400&&m.water()==40&&bottom.tank(0).amount()==0,"blocked gas keeps all inputs");
            top.tank(0).drain(24000,true);
        });
        h.runAfterDelay(210,()->{
            h.assertTrue(m.energy()==0&&m.water()==0&&bottom.tank(0).available("ic2:hydrogen")==26&&top.tank(0).available("ic2:oxygen")==13,"electrolysis");
            h.succeed();
        });
    }
    static void pump(GameTestHelper h){
        var pump=put(h,3,2,3,"pump",Direction.EAST);
        var source=put(h,4,2,3,"iron_tank");
        pump.putEnergy(40);source.tank(0).fill("ic2:coolant",1789,true);
        pump.setItem(INPUT,stack("fluid_cell"));
        h.runAfterDelay(16,()->h.assertTrue(source.tank(0).amount()==1789&&pump.tank(0).amount()==0,"no speculative drain"));
        h.runAfterDelay(25,()->{
            h.assertTrue(source.tank(0).amount()==789&&pump.tank(0).amount()==0&&fluid(pump.getItem(OUT)).equals("ic2:coolant"),"pump to cell");
            h.succeed();
        });
    }
    static void snow(GameTestHelper h){
        var m=put(h,3,2,3,"compressor");
        var first=put(h,4,2,3,"pump");var second=put(h,3,2,4,"pump");
        first.tank(0).fill("minecraft:water",320,true);second.tank(0).fill("minecraft:water",720,true);
        m.putEnergy(600);
        h.runAfterDelay(304,()->{
            expect(h,m,OUT,"minecraft:snowball",1);h.assertTrue(first.water()+second.water()==40,"only 1000 mB");h.succeed();
        });
    }
    private static ItemStack charged(String id){var s=stack(id);charge(s,Charge.capacity(s));return s;}
    static void shaft(GameTestHelper h){
        var m=put(h,5,4,5,"miner");
        m.setItem(Miner.DRILL,charged("diamond_drill"));m.setItem(Miner.PIPE,stack("mining_pipe"));
        h.setBlock(new BlockPos(5,3,5),Blocks.STONE);
        m.putEnergy(1000);
        h.runAfterDelay(54,()->{
            h.assertTrue(m.energy()==0&&m.progress()==50&&!m.getItem(Miner.PIPE).isEmpty(),"waiting for depth surcharge");
            m.putEnergy(300);
        });
        h.runAfterDelay(61,()->{
            expect(h,m,Miner.BUFFER,"minecraft:cobblestone",1);
            h.assertTrue(h.getBlockState(new BlockPos(5,3,5)).getValueOrElse(Mining.Pipe.TIP,false),"extended pipe");
            m.setItem(Miner.DRILL,ItemStack.EMPTY);m.setItem(Miner.PIPE,new ItemStack(Items.DIRT));
        });
        h.runAfterDelay(88,()->{
            expect(h,m,Miner.BUFFER+1,"mining_pipe",1);
            h.assertTrue(h.getBlockState(new BlockPos(5,3,5)).is(Blocks.DIRT)&&m.energy()==158,"withdraw and refill "+m.energy());h.succeed();
        });
    }
    static void branch(GameTestHelper h){
        var m=put(h,5,4,5,"miner");
        m.setItem(Miner.DRILL,charged("diamond_drill"));m.setItem(Miner.SCANNER,charged("scanner"));m.setItem(Miner.PIPE,stack("mining_pipe"));
        h.setBlock(new BlockPos(6,3,5),Blocks.STONE);h.setBlock(new BlockPos(7,3,5),Blocks.DIAMOND_ORE);
        m.putEnergy(1000);
        for(int t=10;t<=130;t+=10)h.runAfterDelay(t,()->m.putEnergy(500));
        h.runAfterDelay(138,()->{
            expect(h,m,Miner.BUFFER,"minecraft:cobblestone",1);expect(h,m,Miner.BUFFER+1,"minecraft:diamond",1);
            h.assertTrue(h.getBlockState(new BlockPos(7,3,5)).isAir(),"mined along branch");h.succeed();
        });
    }
    static void wet(GameTestHelper h){
        var m=put(h,5,4,5,"miner");
        var pump=put(h,6,4,5,"pump",Direction.UP);
        m.setItem(Miner.DRILL,charged("diamond_drill"));m.setItem(Miner.PIPE,stack("mining_pipe"));
        var p=new BlockPos(5,3,5);
        for(var d:Direction.values())if(d!=Direction.UP)h.setBlock(p.relative(d),Blocks.STONE);
        h.setBlock(p,Blocks.WATER);
        pump.putEnergy(40);m.putEnergy(200);
        h.runAfterDelay(54,()->{
            h.assertTrue(pump.water()==1000&&h.getBlockState(p).getValueOrElse(Mining.Pipe.TIP,false),"miner requested water removal, pumped "+pump.water());
            h.succeed();
        });
    }
    static void advanced(GameTestHelper h){
        var m=(Miner)put(h,5,4,5,"advanced_miner");var bin=put(h,6,4,5,"item_buffer_2");
        var reg=h.getLevel().registryAccess();var saved=m.saveCustomOnly(reg);var at=m.getBlockPos().below().west(2);
        saved.putIntArray("MineTarget",new int[]{at.getX(),at.getY(),at.getZ()});
        m.loadCustomOnly(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,reg,saved));
        m.action(1,null);m.action(2,null);
        m.setItem(Miner.SCANNER,charged("scanner"));m.template(3,new ItemStack(Items.DIAMOND_ORE));m.putEnergy(2000);
        h.setBlock(new BlockPos(4,3,5),Blocks.STONE);h.setBlock(new BlockPos(5,3,5),Blocks.DIAMOND_ORE);
        h.runAfterDelay(25,()->{
            expect(h,bin,0,"minecraft:diamond_ore",1);
            h.assertTrue(h.getBlockState(new BlockPos(4,3,5)).is(Blocks.STONE)&&m.energy()==1360&&m.scanPosition().equals(m.getBlockPos().below()),"whitelist, two 64 scans and 512 EU extraction");
            h.succeed();
        });
    }
}
