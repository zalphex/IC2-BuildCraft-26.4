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

import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.parameters.*;
import net.minecraft.world.phys.Vec3;

final class TreeChecks {
    static void tap(GameTestHelper h){
        var level=h.getLevel();var cell=new BlockPos(4,2,4);var pos=h.absolutePos(cell);
        var wet=state("rubber_wood").setValue(RubberWood.RESIN,RubberWood.Resin.WET_EAST);
        h.setBlock(cell,wet);
        var user=h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var hand=net.minecraft.world.InteractionHand.MAIN_HAND;
        var tool=stack("treetap");user.setItemInHand(hand,tool);
        java.util.function.Predicate<Direction> use=d->user.getItemInHand(hand).getItem().useOn(
            new net.minecraft.world.item.context.UseOnContext(user,hand,new net.minecraft.world.phys.BlockHitResult(
                Vec3.atCenterOf(pos),d,pos,false))).consumesAction();
        h.assertTrue(!use.test(Direction.NORTH)&&tool.getDamageValue()==0,"no use on plain side");
        h.assertTrue(use.test(Direction.EAST)&&tool.getDamageValue()==1,"one tap");
        var dry=level.getBlockState(pos);
        h.assertTrue(dry.getValue(RubberWood.RESIN)==RubberWood.Resin.DRY_EAST,"wet to dry");
        var drops=level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,new net.minecraft.world.phys.AABB(pos));
        h.assertTrue(!drops.isEmpty()&&drops.size()<=3&&drops.stream().allMatch(e->e.getItem().is(ic("resin"))&&
            e.hasPickUpDelay()&&Math.abs(e.getX()-pos.getX()-.8)<1e-5),"resin ejected at the hole");
        var rng=new Roll(){
            @Override public int nextInt(int bound){if(bound!=7)throw new AssertionError("not a 1/7 regeneration roll");return 0;}
        };
        dry.randomTick(level,pos,rng);
        h.assertTrue(level.getBlockState(pos)==wet,"wet regeneration");
        var tap=stack("electric_treetap");user.setItemInHand(hand,tap);
        var battery=stack("batpack");Charge.set(battery,200);
        user.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST,battery);Charge.set(tap,49);
        h.assertTrue(!use.test(Direction.EAST)&&Charge.get(tap)==49&&Charge.get(battery)==200&&level.getBlockState(pos)==wet,"not enough stored charge");
        Charge.set(tap,10000);
        h.assertTrue(use.test(Direction.EAST)&&Charge.get(tap)==10000&&Charge.get(battery)==150,"exact debit and recharge");
        h.assertTrue(level.getBlockState(pos)==dry,"electric also leaves a dry hole");
        h.succeed();
    }
    private static BlockState state(String id){return ((BlockItem)ic(id)).getBlock().defaultBlockState();}
    private static class Roll extends LegacyRandomSource {
        int growth=-1,requests;
        float value;
        Roll(){super(521);}
        @Override public int nextInt(int bound){
            if(bound==30&&growth>=0){requests++;return growth;}
            return super.nextInt(bound);
        }
        @Override public float nextFloat(){return value;}
    }
    static void grow(GameTestHelper h){
        var level=h.getLevel();var root=new BlockPos(5,1,5);
        var p=h.absolutePos(root);var sapling=state("rubber_sapling");
        h.setBlock(root.below(),Blocks.DIRT);h.setBlock(root,sapling);
        h.setBlock(root.above(),Blocks.STONE);
        var meal=new ItemStack(Items.BONE_MEAL,2);
        h.assertTrue(BoneMealItem.growCrop(meal,level,p)&&meal.getCount()==1,"meal consumed on blocked growth");
        h.assertTrue(level.getBlockState(p).is(sapling.getBlock())&&level.getBlockState(p.above()).is(Blocks.STONE),"blocked tree keeps sapling");
        h.setBlock(root.above(),Blocks.AIR);
        h.assertTrue(BoneMealItem.growCrop(meal,level,p)&&meal.isEmpty(),"apply meal");
        h.assertTrue(level.getBlockState(p).getBlock() instanceof RubberWood,"one bone meal with headroom grows the tree");
        int logs=0,holes=0;
        for(int i=0;i<5;i++){
            var s=level.getBlockState(p.above(i));
            if(s.getBlock() instanceof RubberWood){logs++;if(s.getValue(RubberWood.RESIN).wet())holes++;}
        }
        h.assertTrue(logs>=3&&logs<=5&&holes<=3,"trunk and knot limit under test roof");
        h.succeed();
    }
    static void sunlight(GameTestHelper h){
        var level=h.getLevel();var root=new BlockPos(5,1,5);var p=h.absolutePos(root);var sapling=state("rubber_sapling");
        h.setBlock(root.below(),Blocks.GRASS_BLOCK);h.setBlock(root,sapling);
        h.setBlock(root.above().east(),Blocks.SEA_LANTERN);
        checkLight(h,p,sapling);
    }
    private static void checkLight(GameTestHelper h,BlockPos p,BlockState s){
        var level=h.getLevel();
        if(level.getMaxLocalRawBrightness(p.above())<9){h.runAfterDelay(1,()->checkLight(h,p,s));return;}
        var rng=new Roll();rng.growth=1;
        s.randomTick(level,p,rng);
        h.assertTrue(rng.requests==1&&level.getBlockState(p)==s,"one in thirty");
        rng.growth=0;s.randomTick(level,p,rng);
        h.assertTrue(rng.requests==2&&level.getBlockState(p).getBlock() instanceof RubberWood,"one stage on lucky tick");
        h.succeed();
    }
    static void fire(GameTestHelper h){
        var level=h.getLevel();var p=h.absolutePos(new BlockPos(4,2,4));var side=Direction.NORTH;
        var leaves=state("rubber_leaves");var wood=state("rubber_wood");
        for(var knot:RubberWood.Resin.values()){
            var s=wood.setValue(RubberWood.RESIN,knot);
            boolean push=PistonBaseBlock.isPushable(s,level,p,Direction.SOUTH,true,Direction.SOUTH);
            h.assertTrue(push==(knot.direction()==null),"piston on "+knot);
            h.assertTrue(s.getIgniteOdds(level,p,side)==4&&s.getBurnOdds(level,p,side)==20,"wood fire properties");
        }
        h.assertTrue(leaves.getIgniteOdds(level,p,side)==30&&leaves.getBurnOdds(level,p,side)==20,"leaf fire properties");
        var wet=leaves.setValue(LeavesBlock.WATERLOGGED,true);
        h.assertTrue(wet.getIgniteOdds(level,p,side)==0&&wet.getBurnOdds(level,p,side)==0,"waterlogged leaves");
        for(int distance=1;distance<=7;distance++){
            var s=leaves.setValue(LeavesBlock.DISTANCE,distance);
            h.assertTrue(s.isRandomlyTicking()==(distance>4)&&!s.setValue(LeavesBlock.PERSISTENT,true).isRandomlyTicking(),"natural leaf support "+distance);
        }
        h.succeed();
    }
    static void drops(GameTestHelper h){
        var w=h.getLevel();var p=h.absolutePos(new BlockPos(4,2,4));var leaves=state("rubber_leaves");
        var table=w.getServer().reloadableRegistries().getLootTable(leaves.getBlock().getLootTable().orElseThrow());
        var dice=new Roll();
        int[] chances={35,31,27,19,10,10};
        for(int i=0;i<chances.length;i++){
            var params=new LootParams.Builder(w).withParameter(LootContextParams.ORIGIN,Vec3.atCenterOf(p))
                .withParameter(LootContextParams.BLOCK_STATE,leaves).withParameter(LootContextParams.TOOL,Mining.tool(w,false,i))
                .create(LootContextParamSets.BLOCK);
            float threshold=1f/chances[i];
            dice.value=Math.nextDown(threshold);
            var result=table.getRandomItems(params,dice);
            h.assertTrue(result.size()==1&&result.get(0).is(ic("rubber_sapling")),"below threshold at fortune "+i);
            dice.value=threshold;
            h.assertTrue(table.getRandomItems(params,dice).isEmpty(),"threshold at fortune "+i);
        }
        for(var tool:List.of(new ItemStack(Items.SHEARS),Mining.tool(w,true,0))){
            var out=Block.getDrops(leaves,w,p,null,null,tool);
            h.assertTrue(out.size()==1&&out.getFirst().is(ic("rubber_leaves")),"only leaves from shear or silk");
        }
        h.succeed();
    }
}
