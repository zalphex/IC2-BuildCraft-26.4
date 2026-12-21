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

import static industry.check.FreightChecks.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import static net.minecraft.core.Direction.*;

final class EndPipeChecks {
    static void vacuum(GameTestHelper h){
        var box=bin(h,2,4);var obsidian=(Obsidian)pipe(h,3,4,"obsidian");
        h.runAfterDelay(3,()->{
            var w=h.getLevel();var p=Vec3.atCenterOf(obsidian.getBlockPos().east(3));
            var item=new ItemEntity(w,p.x,p.y,p.z,new ItemStack(Items.STONE,16),0,0,0);
            item.setNoGravity(true);w.addFreshEntity(item);
            long power=obsidian.accept(5*MJ,true);
            h.assertTrue(power==5*MJ&&item.getItem().getCount()==16,"vacuum simulation "+power);
            h.assertTrue(obsidian.accept(5*MJ,false)==5*MJ&&item.getItem().getCount()==12&&obsidian.amount()==4,"distance + item cost");
            var close=Vec3.atCenterOf(obsidian.getBlockPos()).relative(EAST,.43);
            h.setBlock(3,1,4,Blocks.STONE);
            var gem=new ItemEntity(w,close.x,close.y,close.z,new ItemStack(Items.DIAMOND,2),0,0,0);
            w.addFreshEntity(gem);
            h.runAfterDelay(36,()->{
                h.assertTrue(n(box,Items.STONE)==4&&n(box,Items.DIAMOND)==2&&item.getItem().getCount()==12&&obsidian.amount()==0,"contact "+n(box,Items.DIAMOND)+" at "+gem.position()+" ticks "+gem.tickCount+" in pipe "+obsidian.loads()+" vacuum "+n(box,Items.STONE));
                item.discard();h.succeed();
            });
        });
    }
    static void strip(GameTestHelper h){
        var box=bin(h,2,3);var d=(Stripes)pipe(h,3,3,"stripes");var p=d.getBlockPos().east();
        h.setBlock(4,2,3,Blocks.STONE);
        h.runAfterDelay(4,()->{
            h.assertTrue(d.selected()==EAST&&d.demand()==256*MJ,"automatic stripes direction");
            d.accept(80*MJ,false);
            h.runAfterDelay(6,()->h.assertTrue(!h.getLevel().isEmptyBlock(p)&&d.micro()==20*MJ,"10 MJ per tick "+d.micro()));
            h.runAfterDelay(83,()->{
                h.assertTrue(n(box,Items.COBBLESTONE)==1&&h.getLevel().isEmptyBlock(p)&&d.micro()==0,"harvest "+d.loads()+" stored "+d.micro());
                d.inject(new ItemStack(Items.DIRT,3),WEST,-1,.12,false);
                h.runAfterDelay(86,()->{
                    h.assertTrue(h.getLevel().getBlockState(p).is(Blocks.DIRT)&&n(box,Items.DIRT)==2,"place one, return rest "+h.getLevel().getBlockState(p.east())+" / "+h.getLevel().getBlockState(p.west())+" / "+d.loads()+" "+h.getLevel().getBlockState(p)+" "+n(box,Items.DIRT));h.succeed();
                });
            });
        });
    }
    static void plough(GameTestHelper h){
        var box=bin(h,2,4);var d=(Stripes)pipe(h,3,4,"stripes");var p=d.getBlockPos().east().below();
        h.setBlock(4,1,4,Blocks.DIRT);h.setBlock(4,1,5,Blocks.WATER);
        h.runAfterDelay(4,()->{
            d.inject(new ItemStack(Items.IRON_HOE),WEST,-1,.12,false);
            h.runAfterDelay(18,()->{
                h.assertTrue(h.getLevel().getBlockState(p).is(Blocks.FARMLAND),"hoe");
                d.inject(new ItemStack(Items.WHEAT_SEEDS,5),WEST,-1,.12,false);
                h.runAfterDelay(95,()->{
                    h.assertTrue(h.getLevel().getBlockState(p.above()).is(Blocks.WHEAT)&&n(box,Items.WHEAT_SEEDS)==4&&n(box,Items.IRON_HOE)==1&&box.getItem(0).getDamageValue()==1,"plant, return hoe "+box.getItem(0)+" "+n(box,Items.WHEAT_SEEDS));h.succeed();
                });
            });
        });
    }
    static void extend(GameTestHelper h){
        var box=bin(h,1,4);var line=pipe(h,2,4,"gold");
        var d=(Stripes)pipe(h,3,4,"stripes");var pos=d.getBlockPos();
        h.runAfterDelay(4,()->{
            d.inject(Brush.color(bs("stone_transport_pipe",2),6),WEST,-1,.1,false);
            h.runAfterDelay(160,()->{
                var next=(Stripes)h.getLevel().getBlockEntity(pos.east());
                h.assertTrue(next!=null&&h.getLevel().getBlockEntity(pos) instanceof ItemDuct middle&&middle.color()==6&&n(box,BuildCraft.item("stone_transport_pipe"))==1,"extension or return "+box.getItem(0)+" next "+next+" old "+h.getLevel().getBlockEntity(pos)+" line "+line.loads());
                next.inject(bs("void_transport_pipe"),WEST,-1,.1,false);
                h.runAfterDelay(90,()->{
                    h.assertTrue(h.getLevel().getBlockEntity(pos) instanceof Stripes&&h.getLevel().isEmptyBlock(pos.east())&&n(box,BuildCraft.item("stone_transport_pipe"))==2&&n(box,BuildCraft.item("void_transport_pipe"))==1,"retraction or return "+box.getItem(0)+" / "+box.getItem(1));h.succeed();
                });
            });
        });
    }
    static void iron(GameTestHelper h){
        var a=bin(h,2,4);var iron=pipe(h,3,4,"iron");var b=bin(h,4,4);
        h.runAfterDelay(3,()->{
            iron.select(WEST);
            iron.inject(new ItemStack(Items.EMERALD,6),WEST,-1,.12,false);
            iron.inject(new ItemStack(Items.DIAMOND,3),EAST,-1,.12,false);
            h.runAfterDelay(22,()->{
                h.assertTrue(n(a,Items.EMERALD)==6&&n(a,Items.DIAMOND)==3&&b.isEmpty(),"iron forced bounce");h.succeed();
            });
        });
    }
}
