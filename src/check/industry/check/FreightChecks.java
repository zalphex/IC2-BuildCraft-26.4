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

import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import static net.minecraft.core.Direction.*;

final class FreightChecks {
    static final long MJ=Station.MJ;
    static ItemDuct pipe(GameTestHelper h,int x,int z,String material){
        return (ItemDuct)bc(h,x,2,z,material+"_transport_pipe");
    }
    static BarrelBlockEntity bin(GameTestHelper h,int x,int z){
        h.setBlock(x,2,z,Blocks.BARREL);return h.getBlockEntity(new BlockPos(x,2,z),BarrelBlockEntity.class);
    }
    static int n(BarrelBlockEntity bin,Item item){return bin.countItem(item);}
    static void extract(GameTestHelper h){
        var source=bin(h,1,3);source.setItem(0,new ItemStack(Items.DIAMOND,29));
        var wood=pipe(h,2,3,"wooden");var gold=pipe(h,3,3,"gold");var stone=pipe(h,4,3,"stone");
        var dest=put(h,5,2,3,"wooden_storage_box");
        h.runAfterDelay(3,()->{
            var input=Joules.at(h.getLevel(),wood.getBlockPos(),UP);
            h.assertTrue(wood.connected(WEST)&&input!=null&&input.fromRedstone(),"no wooden intake");
            h.assertTrue(input.demand()==29*MJ&&input.accept(999999,false)==0&&input.accept(15*MJ,true)==15*MJ&&wood.amount()==0,"bad simulated extraction");
            h.assertTrue(input.accept(5*MJ+300,false)==5*MJ&&input.accept(10*MJ,false)==10*MJ,"extraction rounding");
            h.assertTrue(wood.amount()==15&&wood.loads().size()==1&&wood.loads().getFirst().duration()==10&&n(source,Items.DIAMOND)==14,"cost or merge "+wood.loads());
            h.runAfterDelay(6,()->{
                var copy=(ItemDuct)restore(h,wood);
                var drops=new ArrayList<ItemStack>();copy.addDrops(drops);
                h.assertTrue(copy.amount()==15&&copy.loads().getFirst().inward()&&drops.size()==1&&drops.getFirst().getCount()==15,"save/drop");
                var reg=h.getLevel().registryAccess();
                wood.loadCustomOnly(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,reg,wood.saveCustomOnly(reg)));
            });
            h.runAfterDelay(65,()->{
                h.assertTrue(wood.amount()+stone.amount()+gold.amount()==0&&dest.countItem(Items.DIAMOND)==15&&n(source,Items.DIAMOND)==14,
                    "deposited "+dest.countItem(Items.DIAMOND)+" in flight "+wood.loads()+stone.loads()+gold.loads());h.succeed();
            });
        });
    }
    static void split(GameTestHelper h){
        bin(h,3,3);var d=pipe(h,4,3,"diamond");var east=bin(h,5,3);var north=bin(h,4,2);var south=bin(h,4,4);
        d.template(EAST.ordinal()*9,new ItemStack(Items.COAL,6));d.template(NORTH.ordinal()*9,new ItemStack(Items.COAL,4));
        d.template(NORTH.ordinal()*9+1,new ItemStack(Items.DIAMOND,3));
        h.runAfterDelay(4,()->{
            h.assertTrue(d.inject(new ItemStack(Items.COAL,25),WEST,-1,.12,false)==25,"insert coal");
            d.inject(new ItemStack(Items.DIAMOND,5),WEST,4,.12,false);
            d.inject(stack("tin_ingot",13),WEST,-1,.12,false);
            h.runAfterDelay(19,()->{
                h.assertTrue(n(east,Items.COAL)==15&&n(north,Items.COAL)==10&&n(north,Items.DIAMOND)==5&&n(south,ic("tin_ingot"))==13,
                    "weighted or fallback "+n(east,Items.COAL)+"/"+n(north,Items.COAL)+" "+n(north,Items.DIAMOND)+" "+n(south,ic("tin_ingot")));
                h.succeed();
            });
        });
    }
    static void retry(GameTestHelper h){
        var from=bin(h,2,3);var clay=pipe(h,3,3,"clay");var nearly=bin(h,4,3);
        for(int i=0;i<nearly.getContainerSize();i++)nearly.setItem(i,new ItemStack(Items.STONE,i==0?60:64));
        var next=pipe(h,3,4,"gold");var to=bin(h,3,5);
        h.runAfterDelay(4,()->{
            clay.inject(new ItemStack(Items.STONE,24),WEST,-1,.125,false);
            h.runAfterDelay(55,()->{
                h.assertTrue(n(nearly,Items.STONE)==64*27&&n(to,Items.STONE)==20&&n(from,Items.STONE)==0&&clay.amount()+next.amount()==0,
                    "partial fallback "+n(nearly,Items.STONE)+" / "+n(to,Items.STONE)+" -> "+clay.loads()+next.loads());h.succeed();
            });
        });
    }
    static void color(GameTestHelper h){
        bin(h,1,3);var l=pipe(h,2,3,"lapis");var d=pipe(h,3,3,"daizuli");
        var a=bin(h,4,3);var b=bin(h,3,4);
        h.runAfterDelay(3,()->{
            d.select(SOUTH);
            l.inject(new ItemStack(Items.APPLE,5),WEST,14,.12,false);
            d.inject(new ItemStack(Items.REDSTONE,3),WEST,2,.12,false);
            h.runAfterDelay(45,()->{
                h.assertTrue(n(a,Items.REDSTONE)==3&&n(b,Items.APPLE)==5,"dye or direction");h.succeed();
            });
        });
    }
    static void tx(GameTestHelper h){
        var a=bin(h,2,3);var d=pipe(h,3,3,"void");a.setItem(0,new ItemStack(Items.COAL,12));
        h.runAfterDelay(4,()->{
            var dest=Transport.items(h.getLevel(),d.getBlockPos(),WEST);var r=ItemResource.of(a.getItem(0));
            try(var tx=Transaction.open(null)){
                h.assertTrue(dest.insert(0,r,3,tx)==3,"open");
                try(var inner=Transaction.open(tx)){dest.insert(0,r,4,inner);inner.commit();}
            }
            h.assertTrue(d.amount()==0,"rolled back insert leaked");
            var source=Transport.items(h.getLevel(),a.getBlockPos(),EAST);
            h.assertTrue(Transport.moveItems(source,dest,item->true,5)==5&&n(a,Items.COAL)==7&&d.amount()==5,"commit failed");
            h.runAfterDelay(80,()->{
                h.assertTrue(d.amount()==0&&n(a,Items.COAL)==7,"void or rollback");h.succeed();
            });
        });
    }
    static void filter(GameTestHelper h){
        var a=bin(h,2,3);var wood=pipe(h,3,3,"diamond_wooden");var dest=bin(h,4,3);
        a.setItem(0,new ItemStack(Items.STONE,12));a.setItem(1,new ItemStack(Items.FLINT,12));a.setItem(2,new ItemStack(Items.COAL,12));
        wood.template(1,new ItemStack(Items.COAL));wood.template(6,new ItemStack(Items.FLINT));
        h.runAfterDelay(4,()->{
            wood.select(WEST);
            h.assertTrue(wood.accept(30*MJ,false)==MJ&&n(a,Items.FLINT)==11,"whitelist");
            wood.action(1,null);h.assertTrue(wood.accept(30*MJ,false)==MJ&&n(a,Items.STONE)==11,"blacklist");
            wood.action(2,null);
            h.assertTrue(wood.accept(30*MJ,true)==MJ&&wood.accept(30*MJ,false)==MJ&&n(a,Items.COAL)==11&&wood.currentFilter()==6,"round robin first "+wood.currentFilter());
            h.assertTrue(wood.accept(30*MJ,false)==MJ&&n(a,Items.FLINT)==10&&wood.currentFilter()==1,"round robin second");
            var copy=(ItemDuct)restore(h,wood);
            h.assertTrue(copy.currentFilter()==1&&copy.mode()==2&&copy.ghost(1).is(Items.COAL),"filter persistence");
            h.runAfterDelay(32,()->{
                h.assertTrue(n(dest,Items.STONE)==1&&n(dest,Items.COAL)==1&&n(dest,Items.FLINT)==2,"output counts");h.succeed();
            });
        });
    }
    static void emzuli(GameTestHelper h){
        var a=bin(h,2,3);var e=pipe(h,3,3,"emzuli");var dest=bin(h,4,3);
        a.setItem(0,new ItemStack(Items.STONE,12));a.setItem(1,new ItemStack(Items.FLINT,12));
        e.template(0,new ItemStack(Items.FLINT));e.template(3,new ItemStack(Items.STONE));
        e.action(0,null);e.action(7,null);
        h.runAfterDelay(4,()->{
            e.select(WEST);h.assertTrue(e.accept(4*MJ,false)==0,"no active gates");
            e.enablePreset(0);e.enablePreset(3);
            h.assertTrue(e.accept(4*MJ,false)==4*MJ&&e.accept(3*MJ,false)==3*MJ,"preset extraction");
            h.assertTrue(e.loads().size()==2&&e.loads().getFirst().dye()==0&&e.loads().getLast().dye()==15,"dye preservation");
            h.runAfterDelay(32,()->{
                h.assertTrue(e.activeSlots()==0&&e.demand()==0&&n(dest,Items.STONE)==3&&n(dest,Items.FLINT)==4,"cycle and TTL");h.succeed();
            });
        });
    }
    static void listSplit(GameTestHelper h){
        bin(h,3,3);var d=pipe(h,4,3,"diamond");var east=bin(h,5,3);var north=bin(h,4,2);var south=bin(h,4,4);
        var tools=bs("list");var patterns=NonNullList.withSize(18,ItemStack.EMPTY);
        patterns.set(0,new ItemStack(Items.IRON_PICKAXE));patterns.set(9,new ItemStack(Items.COPPER_INGOT));
        StockList.write(tools,patterns,3,4);StockList.label(tools,"Медь и кирки");
        var fuel=bs("list");StockList.write(fuel,List.of(bs("oil_bucket")),4,0);
        d.template(EAST.ordinal()*9,tools);d.template(NORTH.ordinal()*9,fuel);
        var clean=stack("fluid_cell");var examples=StockList.examples(bs("oil_bucket"),4,List.of(clean,new ItemStack(Items.BUCKET),stack("fluid_cell"),new ItemStack(Items.WATER_BUCKET)));
        h.assertTrue(Stacks.volume(clean)==0&&examples.size()==1&&Stacks.volume(examples.getFirst())==1000
            &&"buildcraft:oil".equals(Stacks.fluid(examples.getFirst())),"create filled examples on copies");
        h.runAfterDelay(4,()->{
            var saved=(ItemDuct)restore(h,d);
            h.assertTrue("Медь и кирки".equals(StockList.label(saved.ghost(EAST.ordinal()*9))),"list in filter survives serialization");
            for(var stack:List.of(stack("bronze_pickaxe"),stack("drill"),stack("copper_plate",7),new ItemStack(Items.RAW_COPPER,4),
                    stack("iron_plate",2),filled("buildcraft:oil",475),filled("minecraft:water",391)))
                h.assertTrue(d.inject(stack.copy(),WEST,4,.12,false)==stack.getCount(),"filter accepts "+stack);
            h.runAfterDelay(21,()->{
                h.assertTrue(n(east,ic("bronze_pickaxe"))==1&&n(east,ic("copper_plate"))==7&&n(east,Items.RAW_COPPER)==4,"material or exact tool");
                h.assertTrue(n(north,ic("fluid_cell"))==1&&Stacks.volume(north.getItem(0))==475&&Stacks.fluid(north.getItem(0)).equals("buildcraft:oil"),"fluid");
                h.assertTrue(n(south,ic("drill"))==1&&n(south,ic("iron_plate"))==2&&n(south,ic("fluid_cell"))==1&&d.amount()==0,"default");
                h.succeed();
            });
        });
    }
    static void list(GameTestHelper h){
        var l=bs("list");var patterns=NonNullList.withSize(18,ItemStack.EMPTY);
        patterns.set(0,stack("tin_ingot"));patterns.set(9,new ItemStack(Items.COAL));
        StockList.write(l,patterns,4,0);
        h.assertTrue(StockList.matches(l,stack("tin_dust"))&&StockList.matches(l,new ItemStack(Items.COAL))&&!StockList.matches(l,stack("iron_dust")),"ore material");
        patterns.set(0,new ItemStack(Items.WATER_BUCKET));StockList.write(l,patterns,2,0);
        h.assertTrue(StockList.matches(l,new ItemStack(Items.LAVA_BUCKET))&&!StockList.matches(l,filled("minecraft:water",1000)),"bucket type");
        StockList.write(l,patterns,4,0);
        h.assertTrue(StockList.matches(l,filled("minecraft:water",1000))&&!StockList.matches(l,new ItemStack(Items.LAVA_BUCKET)),"fluid material");
        h.assertTrue(!StockList.matches(stack("copper_cable"),stack("bare_copper_cable")),"cable insulation");
        h.succeed();
    }
}
