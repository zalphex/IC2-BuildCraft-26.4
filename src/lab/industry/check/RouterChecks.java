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
final class RouterChecks {
    static ItemStack directed(String key,Direction face,int n){
        var s=stack(key+"_upgrade",n);Upgrade.direct(s,face);return s;
    }
    static void sort(GameTestHelper h){
        var m=(ItemRouter)put(h,3,2,3,"sorting_machine");
        var preferred=put(h,4,2,3,"item_buffer_2");
        var mixed=put(h,3,1,3,"item_buffer_2");
        m.template(Direction.EAST.ordinal()*7+3,stack("tin_plate",4));
        m.setItem(0,stack("tin_plate",11));m.setItem(1,stack("iron_plate",2));
        m.putEnergy(380);
        h.assertTrue(m.upgradeCount()==3&&!m.canPlaceItem(UPGRADE,stack("pulling_upgrade"))&&m.canPlaceItem(UPGRADE,stack("transformer_upgrade")),"only transformers");
        var other=copy(h,m);
        h.assertTrue(other.ghost(38).getCount()==4&&other.ghost(38).is(ic("tin_plate")),"template lot size");
        h.runAfterDelay(6,()->{
            expect(h,m,0,"tin_plate",3);expect(h,preferred,0,"tin_plate",8);expect(h,mixed,0,"iron_plate",2);
            h.assertTrue(m.energy()==180,"20 EU per sorted item");h.succeed();
        });
    }
    static void full(GameTestHelper h){
        var m=put(h,4,1,3,"sorting_machine");
        var other=put(h,5,1,3,"item_buffer_2");
        var fallback=put(h,4,1,4,"item_buffer_2");
        m.action(Direction.SOUTH.ordinal(),null);
        for(int i=1;i<9;i++)other.setItem(i,stack("tin_plate",64));
        other.setItem(0,stack("iron_plate",61));m.setItem(1,stack("iron_plate",4));
        m.template(35,stack("iron_plate",4));m.putEnergy(500);
        h.runAfterDelay(4,()->{
            expect(h,m,1,"iron_plate",4);expect(h,other,0,"iron_plate",61);
            h.assertTrue(m.energy()==500&&fallback.isEmpty(),"lot must not split or leak to default");h.succeed();
        });
    }
    static void priority(GameTestHelper h){
        var m=(ItemRouter)put(h,4,1,3,"weighted_item_distributor",Direction.NORTH);
        var first=put(h,5,1,3,"item_buffer_2");var last=put(h,4,1,4,"item_buffer_2");
        for(int i=1;i<9;i++)first.setItem(i,stack("tin_plate",64));
        first.setItem(0,stack("iron_plate",61));m.setItem(1,stack("iron_plate",17));
        m.action(5,null);m.action(13,null);
        h.assertTrue(((ItemRouter)copy(h,m)).priority().equals(List.of(Direction.EAST,Direction.SOUTH)),"priority serialization");
        h.runAfterDelay(5,()->{
            expect(h,first,0,"iron_plate",64);expect(h,last,0,"iron_plate",14);
            h.assertTrue(m.isEmpty(),"priority overflow");h.succeed();
        });
    }
    static void upgrade(GameTestHelper h){
        var m=put(h,4,1,3,"item_buffer_2");
        var from=put(h,5,1,3,"item_buffer_2");var to=put(h,4,1,4,"item_buffer_2");
        var s=directed("advanced_pulling",Direction.EAST,2);
        Upgrade.patterns(s,List.of(stack("iron_plate")));
        update(s,t->new Upgrade.Setting(1,0,1,0,1).save(t,"meta"));
        m.setItem(UPGRADE,s);m.setItem(UPGRADE+1,directed("ejector",Direction.SOUTH,1));
        from.setItem(0,stack("tin_plate",5));from.setItem(1,stack("iron_plate",12));
        var stored=copy(h,m).getItem(UPGRADE);
        h.assertTrue(Upgrade.patterns(stored,9).getFirst().is(ic("iron_plate"))&&Upgrade.direction(stored)==Direction.EAST,"stored filter");
        h.runAfterDelay(5,()->{
            expect(h,from,0,"tin_plate",5);expect(h,from,1,"iron_plate",0);
            int n=to.getItem(0).getCount();
            h.assertTrue(n>=4&&n<=6&&m.getItem(0).getCount()+n==12,"4/t vs 1/t with filters, delivered "+n);
            h.succeed();
        });
    }
    static void fluids(GameTestHelper h){
        var m=put(h,3,2,3,"tank");
        var from=put(h,3,2,2,"iron_tank");var to=put(h,3,2,4,"bronze_tank");
        from.tank(0).fill("ic2:coolant",2000,true);
        m.setItem(UPGRADE,directed("fluid_pulling",Direction.NORTH,2));
        m.setItem(UPGRADE+1,directed("fluid_ejector",Direction.SOUTH,1));
        h.runAfterDelay(6,()->{
            int n=to.tank(0).amount();
            h.assertTrue(n>=250&&n<=350&&m.tank(0).amount()==n*3&&from.tank(0).amount()==2000-4*n,"directional 200 and 50 mB/t "+n);
            h.succeed();
        });
    }
}
