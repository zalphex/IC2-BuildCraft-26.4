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

import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.*;
import net.minecraft.world.level.block.state.BlockState;

final class FrameChecks {
    static BlockState at(GameTestHelper h,int x,int y,int z){return h.getLevel().getBlockState(h.absolutePos(new BlockPos(x,y,z)));}
    static void structure(GameTestHelper h){
        h.setBlock(1,0,1,Blocks.STONE);h.setBlock(1,0,5,Blocks.STONE);
        put(h,1,1,1,"wood_scaffold");put(h,1,1,5,"reinforced_wood_scaffold");
        var parts=Mining.drops(h.getLevel(),h.absolutePos(new BlockPos(1,1,5)),at(h,1,1,5),new ItemStack(Items.IRON_AXE));
        h.assertTrue(parts.size()==2&&parts.get(0).is(ic("wood_scaffold"))&&parts.get(0).getCount()==1&&parts.get(1).is(Items.STICK)&&parts.get(1).getCount()==2,"wood scaffold salvage "+parts);
        for(int x=2;x<=7;x++){put(h,x,1,1,"wood_scaffold");put(h,x,1,5,"wood_scaffold");}
        h.runAfterDelay(4,()->{
            h.assertTrue(at(h,3,1,1).getBlock() instanceof Scaffold&&at(h,4,1,1).isAir(),"wood span");
            h.assertTrue(at(h,6,1,5).getBlock() instanceof Scaffold&&at(h,7,1,5).isAir(),"reinforced span");
            h.setBlock(1,0,5,Blocks.AIR);
            h.runAfterDelay(4,()->{
                for(int x=1;x<=6;x++)h.assertTrue(at(h,x,1,5).isAir(),"unsupported section "+x);
                h.succeed();
            });
        });
    }
    static void spray(GameTestHelper h){
        var w=h.getLevel();var p=h.absolutePos(new BlockPos(4,1,4));
        for(int i=4;i<7;i++){h.setBlock(i,0,4,Blocks.STONE);put(h,i,1,4,i==4?"wood_scaffold":"iron_scaffold");}
        h.assertTrue(FluidGear.spray(w,null,p,Direction.UP,Direction.WEST,2)==2,"limited breadth-first coating");
        h.assertTrue(at(h,4,1,4).is(((BlockItem)ic("foam")).getBlock())&&at(h,5,1,4).is(((BlockItem)ic("reinforced_foam")).getBlock())&&
            at(h,6,1,4).getBlock() instanceof Scaffold,"wood / iron");
        var user=h.makeMockPlayer(GameType.SURVIVAL);
        user.setItemInHand(InteractionHand.MAIN_HAND,stack("minecraft:sand",2));
        for(var dst:List.of(p,p.east()))w.getBlockState(dst).useItemOn(user.getMainHandItem(),w,user,InteractionHand.MAIN_HAND,
            new BlockHitResult(Vec3.atCenterOf(dst),Direction.UP,dst,false));
        h.assertTrue(at(h,4,1,4).is(((BlockItem)ic("light_gray_wall")).getBlock())&&at(h,5,1,4).is(((BlockItem)ic("reinforced_stone")).getBlock()),"harden both types");
        h.assertTrue(user.getMainHandItem().isEmpty(),"consume sand");h.succeed();
    }
    static void coat(GameTestHelper h){
        var w=h.getLevel();var p=h.absolutePos(new BlockPos(3,1,4));
        var a=put(h,2,1,4,"batbox",Direction.EAST);put(h,3,1,4,"copper_cable");var b=put(h,4,1,4,"batbox",Direction.EAST);
        h.assertTrue(Foam.Covered.apply(w,p),"encase wire");
        var user=h.makeMockPlayer(GameType.SURVIVAL);
        user.setItemInHand(InteractionHand.MAIN_HAND,stack("minecraft:sand"));
        w.getBlockState(p).useItemOn(user.getMainHandItem(),w,user,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(p),Direction.UP,p,false));
        a.putEnergy(64);
        h.runAfterDelay(4,()->{
            var s=w.getBlockState(p);
            h.assertTrue(s.getBlock() instanceof Foam.Covered&&b.energy()==64&&user.getMainHandItem().isEmpty(),"covered cable transmitted");
            s.getBlock().onDestroyedByPlayer(s,w,p,user,ItemStack.EMPTY,true,s.getFluidState());
            h.assertTrue(w.getBlockState(p).is(((BlockItem)ic("copper_cable")).getBlock()),"restore original wire");
            a.putEnergy(64);h.runAfterDelay(4,()->{h.assertTrue(b.energy()==128,"bare circuit intact");h.succeed();});
        });
    }
    static void tools(GameTestHelper h){
        var m=put(h,3,1,4,"fluid_bottler");
        m.tank(0).fill("ic2:construction_foam",4875,true);
        m.setItem(SECOND,stack("foam_sprayer"));m.putEnergy(200);
        var jet=put(h,4,1,6,"fluid_bottler");jet.tank(0).fill("ic2:construction_foam",1000,true);
        jet.setItem(SECOND,stack("jetpack"));jet.putEnergy(200);
        h.runAfterDelay(105,()->{
            expect(h,m,SECOND,"foam_sprayer",1);
            h.assertTrue(volume(m.getItem(SECOND))==4875&&m.tank(0).amount()==0&&m.getItem(OUT).isEmpty(),"sprayer partial fill stays in place");
            m.tank(0).fill("ic2:construction_foam",3125,true);m.putEnergy(200);
            h.assertTrue(jet.tank(0).amount()==1000&&jet.energy()==200,"reject wrong liquid");
        });
        h.runAfterDelay(211,()->{
            expect(h,m,OUT,"foam_sprayer",1);
            h.assertTrue(volume(m.getItem(OUT))==8000&&m.tank(0).amount()==0&&m.getItem(SECOND).isEmpty(),"full sprayer moved to output");
            h.succeed();
        });
    }
    static void bridge(GameTestHelper h){
        h.setBlock(1,2,2,Blocks.STONE);h.setBlock(6,2,2,Blocks.STONE);
        for(int i=2;i<6;i++)put(h,i,2,2,"rubber_sheet");
        var block=(Sheet)at(h,3,2,2).getBlock();var p=h.absolutePos(new BlockPos(3,2,2));
        h.assertTrue(block.supports(h.getLevel(),p),"two anchors support rubber");
        h.setBlock(6,2,2,Blocks.AIR);
        h.assertTrue(!block.supports(h.getLevel(),p),"one anchor cannot support rubber");h.succeed();
    }
}
