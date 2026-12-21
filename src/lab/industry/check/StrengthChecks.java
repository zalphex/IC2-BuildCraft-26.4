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

import static net.minecraft.world.InteractionHand.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;

final class StrengthChecks {
    static BlockState state(String id){return BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id)).orElseThrow().defaultBlockState();}
    static void state(GameTestHelper h,BlockState s,BlockPos pos,float hardness,float blast){
        var level=h.getLevel();float delay=s.getDestroySpeed(level,pos),shield=s.getExplosionResistance(level,pos,null);
        h.assertTrue(delay==hardness&&Math.abs(blast-shield)<1e-5,"hardness / blast "+s+" "+delay+"/"+shield);
    }
    static void legacy(GameTestHelper h){
        var p=h.absolutePos(new BlockPos(4,2,4));
        state(h,state("ic2:reinforced_door"),p,50,90);
        state(h,state("ic2:iron_fence"),p,5,10);
        state(h,state("ic2:reinforced_stone"),p,80,180);
        state(h,state("ic2:reactor_vessel"),p,40,90);
        state(h,state("ic2:reinforced_glass"),p,5,108);
        state(h,state("ic2:mining_pipe"),p,6,6);
        for(String dye:"white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black".split(" "))
            state(h,state("ic2:"+dye+"_wall"),p,3,18);
        state(h,state("ic2:foam"),p,.01F,6);
        state(h,state("ic2:reinforced_foam"),p,.01F,6);
        state(h,state("ic2:printed_wall"),p,3,18);
        state(h,Blocks.STONE.defaultBlockState(),p,1.5F,6);
        boolean old=IC2Profile.legacyBlastResistance();
        state(h,Blocks.OBSIDIAN.defaultBlockState(),p,50,old?36:1200);
        for(var block:List.of(Blocks.ENCHANTING_TABLE,Blocks.ENDER_CHEST,Blocks.ANVIL,Blocks.CHIPPED_ANVIL,Blocks.DAMAGED_ANVIL)){
            float value=block.getExplosionResistance();
            h.assertTrue(old?value==36:value!=36,"IC2 blast override "+block+" "+value);
        }
        var calculator=new net.minecraft.world.level.ExplosionDamageCalculator();
        for(var block:List.of(Blocks.WATER,Blocks.LAVA))for(int flow:new int[]{0,3}){
            var liquid=block.defaultBlockState().setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL,flow);
            float strength=calculator.getBlockExplosionResistance(null,h.getLevel(),p,liquid,liquid.getFluidState()).orElseThrow();
            float expected=old&&(block==Blocks.WATER||flow==0)?18:100;
            h.assertTrue(strength==expected,"liquid "+liquid+" "+strength+" vs "+expected);
        }
        var wet=Blocks.OAK_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED,true);
        h.assertTrue(calculator.getBlockExplosionResistance(null,h.getLevel(),p,wet,wet.getFluidState()).orElseThrow()==100,"waterlogged slab");
        h.setBlock(new BlockPos(4,2,4),state("ic2:reinforced_glass"));
        var glass=Block.getDrops(h.getLevel().getBlockState(p),h.getLevel(),p,null,null,new ItemStack(Items.DIAMOND_PICKAXE));
        h.assertTrue(glass.size()==1&&glass.getFirst().is(ic("reinforced_glass")),"legacy BlockMultiID glass drop");
        h.succeed();
    }
    static void door(GameTestHelper h){
        var level=h.getLevel();var player=LabPlayers.survival(h);
        var base=h.absolutePos(new BlockPos(4,0,4));var door=base.above();
        player.snapTo(door.getX()+.5,door.getY(),door.getZ()+2.5,180,0);
        h.setBlock(4,0,4,Blocks.STONE);h.setBlock(5,0,4,Blocks.STONE);h.setBlock(3,1,4,Blocks.STONE);
        var supply=stack("reinforced_door",2);player.setItemInHand(MAIN_HAND,supply);
        var side=new BlockHitResult(Vec3.atCenterOf(door.west()).add(.5,0,0),Direction.EAST,door.west(),false);
        var sideUse=supply.useOn(new net.minecraft.world.item.context.UseOnContext(player,MAIN_HAND,side));
        h.assertTrue(!sideUse.consumesAction()&&supply.getCount()==2&&level.isEmptyBlock(door),"horizontal face");
        level.removeBlock(door.west(),false);
        for(int i=0;i<2;i++){
            var under=base.east(i);
            var up=new BlockHitResult(Vec3.atCenterOf(under).add(.45,.5,0),Direction.UP,under,false);
            var direct=supply.useOn(new net.minecraft.world.item.context.UseOnContext(player,MAIN_HAND,up));
            h.assertTrue(direct.consumesAction()&&supply.getCount()==1-i,"one item places two halves "+direct);
            for(int y=1;y<=2;y++){
                var state=level.getBlockState(under.above(y));
                h.assertTrue(state.is(state("ic2:reinforced_door").getBlock())&&state.getValue(DoorBlock.FACING)==Direction.NORTH,"orientation "+state);
                h.assertTrue(state.getValue(DoorBlock.HINGE).ordinal()==i&&!state.getValue(DoorBlock.OPEN),"paired hinges "+i+" "+state);
            }
        }
        level.setBlockAndUpdate(door.above().south(),Blocks.REDSTONE_BLOCK.defaultBlockState());
        for(var half:List.of(door,door.above()))h.assertTrue(level.getBlockState(half).getValue(DoorBlock.OPEN),"power from above");
        level.removeBlock(door.above().south(),false);
        h.assertTrue(!level.getBlockState(door).getValue(DoorBlock.OPEN),"shut on power loss");
        player.setItemInHand(MAIN_HAND,new ItemStack(Items.DIAMOND_PICKAXE));
        h.assertTrue(player.gameMode.destroyBlock(door.above())&&level.isEmptyBlock(door)&&level.isEmptyBlock(door.above()),"upper half removes the lower");
        var drops=level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,new AABB(door).inflate(2),e->e.getItem().is(ic("reinforced_door")));
        h.assertTrue(drops.size()==1&&drops.getFirst().getItem().getCount()==1,"single door drop "+drops);
        h.succeed();
    }
    static void cable(GameTestHelper h){
        var world=h.getLevel();
        var user=h.makeMockPlayer(GameType.SURVIVAL);
        var p=h.absolutePos(new BlockPos(3,2,4));
        put(h,3,2,4,"copper_cable");
        state(h,world.getBlockState(p),p,.5F,.5F);
        h.assertTrue(Foam.Covered.apply(world,p),"soft coating");
        var wet=world.getBlockState(p);state(h,wet,p,.01F,.5F);
        user.setItemInHand(MAIN_HAND,new ItemStack(Items.RED_SAND));
        wet.useItemOn(user.getMainHandItem(),world,user,MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(p),Direction.UP,p,false));
        state(h,world.getBlockState(p),p,3,18);
        state(h,wet,p,.01F,.5F);
        h.succeed();
    }
}
