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

final class TransportChecks {
    static ItemStack craft(GameTestHelper h,ItemStack... in){
        var batch=Craft.craft(h.getLevel(),Math.min(3,in.length),(in.length+2)/3,List.of(in),null);
        return batch==null?ItemStack.EMPTY:batch.result();
    }
    static void recipes(GameTestHelper h){
        var blank=ItemStack.EMPTY;var stick=new ItemStack(Items.STICK);
        var gear=craft(h,blank,stick,blank,stick,blank,stick,blank,stick,blank);
        h.assertTrue(gear.is(bs("wooden_gear").getItem()),"wooden gear recipe "+gear);
        var mat=new ItemStack(Items.OAK_PLANKS);
        var glass=of("minecraft:green_stained_glass");
        var pipe=craft(h,mat,glass,mat);
        h.assertTrue(pipe.getCount()==8&&pipe.is(bs("wooden_transport_pipe").getItem())&&Brush.color(pipe)==13,"green transport recipe "+pipe);
        for(int dye=-1;dye<16;dye++){
            var stack=Brush.color(bs("wooden_transport_pipe"),dye);
            var upgraded=craft(h,bs("pipe_sealant"),stack);
            h.assertTrue(upgraded.is(bs("wooden_fluid_pipe").getItem())&&Brush.color(upgraded)==dye,"sealant "+dye+" "+upgraded);
            var base=craft(h,upgraded);
            h.assertTrue(ItemStack.isSameItemSameComponents(base,stack),"undo lost dye "+dye+" "+base);
            var power=craft(h,stack,new ItemStack(Items.REDSTONE));
            var rf=craft(h,power,new ItemStack(Items.REDSTONE));
            h.assertTrue(Settings.rfPipes()?rf.is(bs("wooden_rf_pipe").getItem())&&Brush.color(rf)==dye:rf.isEmpty(),"MJ -> RF "+dye+" "+rf);
            for(String material:List.of("wooden","stone","cobblestone")){
                var mj=Brush.color(bs(material+"_power_pipe"),dye);
                var alt=Brush.color(bs(material+"_rf_pipe"),dye);
                var forward=craft(h,mj,new ItemStack(Items.REDSTONE));
                var backward=craft(h,alt);
                h.assertTrue(Settings.rfPipes()?ItemStack.isSameItemSameComponents(forward,alt)&&ItemStack.isSameItemSameComponents(backward,mj):
                    forward.isEmpty()&&backward.isEmpty(),"RF both directions "+material+" color "+dye+" "+forward+" "+backward);
            }
        }
        var gate=craft(h,bs("nether_brick_and_quartz_gate"));
        h.assertTrue(gate.is(bs("nether_brick_or_quartz_gate").getItem()),"gate logic switch "+gate);
        var e=new ItemStack(Items.REDSTONE);var g=bs("iron_gear");var piston=new ItemStack(Items.PISTON);
        var rf=craft(h,e,e,e,blank,new ItemStack(Items.GLASS),blank,g,piston,g);
        h.assertTrue(rf.isEmpty()!=Settings.enabled("rf_engine"),"RF engine config "+rf);
        var b=Craft.craft(h.getLevel(),1,1,List.of(bs("oil_residue_bucket")),null);
        h.assertTrue(b!=null&&b.result().getCount()==8&&b.result().is(BuildCraft.item("pipe_sealant"))&&b.remainder().getFirst().is(Items.BUCKET),"residue + bucket "+b);
        h.succeed();
    }
    static Duct pipe(GameTestHelper h,int x,int z,String id){return (Duct)bc(h,x,2,z,id);}
    static void joining(GameTestHelper h){
        var a=pipe(h,2,2,"wooden_transport_pipe");var b=pipe(h,3,2,"stone_transport_pipe");
        var c=pipe(h,4,2,"cobblestone_transport_pipe");var d=pipe(h,3,3,"quartz_transport_pipe");
        var e=pipe(h,4,3,"gold_transport_pipe");var f=pipe(h,5,3,"diamond_fluid_pipe");
        h.setBlock(1,2,2,Blocks.CHEST);h.setBlock(2,2,1,Blocks.CHEST);h.setBlock(3,2,4,Blocks.CHEST);
        var s=pipe(h,4,4,"sandstone_transport_pipe");var ww=pipe(h,2,3,"diamond_wooden_transport_pipe");
        h.runAfterDelay(4,()->{
            h.assertTrue(a.connected(Direction.WEST)&&a.connected(Direction.NORTH)&&a.selected()==Direction.WEST,"first extractor orientation "+a.selected());
            h.assertTrue(a.connected(Direction.EAST)&&b.connected(Direction.WEST)&&!b.connected(Direction.SOUTH)&&!c.connected(Direction.WEST),"separate lines");
            h.assertTrue(d.connected(Direction.SOUTH)&&d.connected(Direction.EAST)&&e.connected(Direction.NORTH)&&!e.connected(Direction.EAST),"gold joint or fluid crossover");
            h.assertTrue(!s.connected(Direction.WEST)&&s.connected(Direction.NORTH)&&!ww.connected(Direction.NORTH),"sandstone inventory or two wood");
            d.paint(4);e.paint(13);
            h.runAfterDelay(3,()->{
                h.assertTrue(!d.connected(Direction.EAST)&&!e.connected(Direction.WEST)&&e.connected(Direction.NORTH),"color did not isolate");
                var copy=(Duct)restore(h,e);
                h.assertTrue(copy.color()==13&&Brush.color(copy.product())==13,"lost paint");
                e.paint(-1);
                h.getLevel().removeBlock(a.getBlockPos().west(),false);
                h.runAfterDelay(3,()->{
                    h.assertTrue(e.connected(Direction.WEST)&&d.connected(Direction.EAST)&&a.selected()==Direction.NORTH,"clear or disconnect");h.succeed();
                });
            });
        });
    }
}
