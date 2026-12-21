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
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;

final class BrewChecks {
    private static void give(GameTestHelper h,Barrel b,Player p,String id,int count){
        p.setItemInHand(InteractionHand.MAIN_HAND, stack(id,count));
        h.assertTrue(b.use(p,InteractionHand.MAIN_HAND,Direction.EAST),"barrel rejected "+id);
    }
    static void beer(GameTestHelper h){
        var b=(Barrel)put(h,3,1,3,"barrel");
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        give(h,b,p,"minecraft:wheat",1);
        give(h,b,p,"hops",1);
        give(h,b,p,"minecraft:water_bucket",1);
        h.assertTrue(p.getMainHandItem().is(Items.BUCKET),"water bucket returned");
        give(h,b,p,"minecraft:water_bucket",1);
        h.runAfterDelay(24004,()->{
            h.assertTrue(b.stage()==1&&b.volume()==2,"first ageing stage");
            give(h,b,p,"treetap",1);
            give(h,b,p,"empty_mug",1);
            var drink=p.getMainHandItem();
            int code=data(drink).getIntOr("brew",0);
            h.assertTrue((code&3)==1&&(code>>13)==1&&((code>>7)&7)==3&&((code>>10)&7)==3,"beer type, density and hop ratio");
            int age=b.age();
            h.assertTrue(drink.finishUsingItem(h.getLevel(),p).is(ic("empty_mug"))&&p.hasEffect(MobEffects.MINING_FATIGUE),"drink beer");
            h.runAfterDelay(5,()->{
                h.assertTrue(b.age()==age&&b.volume()==1,"tapped beer stopped ageing");
                var barrel=stack("barrel");
                b.adjustDrop(barrel,false);
                var other=(Barrel)put(h,5,1,5,"barrel");other.placed(p,barrel);
                h.assertTrue(other.packed()==b.packed()&&other.volume()==1&&other.stage()==1,"pack and move barrel");
                h.succeed();
            });
        });
    }
    static void rum(GameTestHelper h){
        var b=(Barrel)put(h,4,1,4,"barrel");
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        give(h,b,p,"minecraft:sugar_cane",2);
        h.runAfterDelay(640,()->{
            p.setItemInHand(InteractionHand.MAIN_HAND,stack("minecraft:sugar_cane"));
            h.assertTrue(!b.use(p,InteractionHand.MAIN_HAND,Direction.NORTH),"recipe locked");
            var snapshot=(Barrel)copy(h,b);
            h.assertTrue(snapshot.age()==b.age()&&snapshot.type()==2&&snapshot.volume()==2,"rum save");
        });
        h.runAfterDelay(2284,()->{
            h.assertTrue(b.age()==2280,"rum full age "+b.age());
            give(h,b,p,"treetap",1);
            give(h,b,p,"empty_mug",1);
            var rum=p.getMainHandItem();
            h.assertTrue(rum.is(ic("booze_mug"))&&((data(rum).getIntOr("brew",0)>>7)&127)==100,"mature rum");
            h.assertTrue(rum.finishUsingItem(h.getLevel(),p).is(ic("empty_mug"))&&p.hasEffect(MobEffects.FIRE_RESISTANCE),"rum effects");
            h.assertTrue(b.volume()==1&&b.age()==1200,"mature barrel after drain");
            h.succeed();
        });
    }
    static void coffee(GameTestHelper h){
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        stack("cold_coffee_mug").finishUsingItem(h.getLevel(),p);
        h.assertTrue(p.getEffect(MobEffects.HASTE).getDuration()==300,"cold coffee");
        stack("dark_coffee_mug").finishUsingItem(h.getLevel(),p);
        h.assertTrue(p.getEffect(MobEffects.SPEED).getDuration()==1500&&p.getEffect(MobEffects.HASTE).getAmplifier()==1,"dark coffee");
        h.succeed();
    }
}
