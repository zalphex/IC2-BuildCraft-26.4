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
final class MatterChecks {
    static void scan(GameTestHelper h){
        var m=(PatternMachine)put(h,3,2,2,"scanner_machine");
        var copy=(PatternMachine)put(h,5,2,2,"replicator");
        m.setItem(INPUT,new ItemStack(Items.COBBLESTONE,2));m.putEnergy(512000);
        h.runAfterDelay(6,()->{
            h.assertTrue(m.state()==PatternMachine.State.NO_STORAGE&&m.energy()==512000,"wait for pattern storage");
            put(h,4,2,2,"pattern_storage");
        });
        h.runAfterDelay(2020,()->{
            h.assertTrue(m.state()==PatternMachine.State.NO_ENERGY&&m.progress()==2000&&m.energy()==0,"pause at 2000");
            m.putEnergy(332800);
        });
        h.runAfterDelay(3325,()->{
            h.assertTrue(m.state()==PatternMachine.State.COMPLETED&&m.progress()==3300&&m.energy()==0,"full scanner cycle");
            expect(h,m,INPUT,"minecraft:cobblestone",1);
            m.action(1,null);m.putEnergy(256);
            copy.tank(0).fill("ic2:uu_matter",1,true);copy.putEnergy(51200);copy.action(5,null);
        });
        h.runAfterDelay(3430,()->{
            h.assertTrue(m.state()==PatternMachine.State.ALREADY_RECORDED&&m.energy()==256,"prevent duplicate scans");
            expect(h,copy,OUT,"minecraft:cobblestone",64);
            h.assertTrue(copy.tank(0).amount()==0&&Math.abs(copy.remainder()-.00036)<1E-10,"fractional mB retained");
            copy.setItem(OUT,ItemStack.EMPTY);
        });
        h.runAfterDelay(3475,()->{
            expect(h,copy,OUT,"minecraft:cobblestone",36);
            h.assertTrue(copy.energy()==0&&copy.remainder()<1E-10,"1 mB yields 100 cobble");h.succeed();
        });
    }
    static void disk(GameTestHelper h){
        var store=(PatternMachine)put(h,3,1,1,"pattern_storage");
        var other=(PatternMachine)put(h,7,1,1,"pattern_storage");
        h.assertTrue(store.record(stack("minecraft:stone"))&&!store.record(stack("minecraft:stone")),"distinct patterns");
        store.setItem(SECOND,stack("crystal_memory"));
        store.action(2,null);
        var disk=copy(h,store).getItem(SECOND);
        h.assertTrue(PatternMachine.disk(disk).is(Items.STONE),"disk survived save");
        other.setItem(SECOND,disk);other.action(3,null);
        var m=(PatternMachine)put(h,7,1,2,"replicator");m.tank(0).fill("ic2:uu_matter",10,true);m.putEnergy(2000);m.action(4,null);
        h.runAfterDelay(6,()->{
            expect(h,m,OUT,"minecraft:stone",1);
            h.assertTrue(other.patterns()==1&&m.energy()==976&&m.mode()==0&&Math.abs(m.remainder()-.00085)<1E-9,"two processing ticks for 0.15 mB");h.succeed();
        });
    }
    static void solid(GameTestHelper h){
        var m=(Fabricator)put(h,3,2,3,"mass_fabricator");
        m.setItem(INPUT,stack("scrap",20));m.putEnergy(1000000);
        h.runAfterDelay(100,()->h.assertTrue(m.consumedScrap()>48000&&m.consumedScrap()<53000,"scrap conversion limited by voltage"));
        h.runAfterDelay(1960,()->{
            expect(h,m,OUT,"matter",1);h.assertTrue(m.getItem(INPUT).isEmpty()&&m.energy()==0&&m.scrap()==0&&m.consumedScrap()==0,"20 scrap plus 1 million EU");
            h.succeed();
        });
    }
    static void amplified(GameTestHelper h){
        var m=(Fabricator)put(h,3,2,3,"matter_generator");
        m.setItem(INPUT,stack("scrap"));m.putEnergy(1000);
        h.runAfterDelay(4,()->{
            h.assertTrue(m.energy()==1000&&m.scrap()==5000,"no multiplication of old charge");m.putEnergy(5000);
        });
        h.runAfterDelay(8,()->{
            h.assertTrue(m.energy()==31000&&m.scrap()==0,"6x amplification");m.putEnergy(969000);
        });
        h.runAfterDelay(13,()->{
            h.assertTrue(m.tank(0).available("ic2:uu_matter")==1&&m.energy()==0,"one millibucket");h.succeed();
        });
    }
}
