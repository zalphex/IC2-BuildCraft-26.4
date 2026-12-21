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

import static industry.ic2.CropCard.byName;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;

final class CropChecks {
    static Crop place(GameTestHelper h,int x,int y,int z){
        var at=new BlockPos(x,y,z);
        h.setBlock(at.below(),Blocks.FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE,7));
        h.setBlock(at,((BlockItem)ic("crop_stick")).getBlock());
        return (Crop)h.getLevel().getBlockEntity(h.absolutePos(at));
    }
    static void seeds(GameTestHelper h){
        h.assertTrue(CropCard.all().size()==52,"all crop cards");
        int states=0;
        for(var c:CropCard.all()){
            var seed=new CropCard.Seed(c,1,7,9,24,4);
            h.assertTrue(seed.equals(CropCard.Seed.from(seed.bag()))&&c.chance(c)==500,"bag round trip "+c.name);
            states+=c.maximum;
        }
        h.assertTrue(states==221,"all crop sprites");
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        var c=place(h,2,1,3);
        p.setItemInHand(InteractionHand.MAIN_HAND,stack("minecraft:sugar_cane",3));c.interact(p,InteractionHand.MAIN_HAND);
        h.assertTrue(c.is("reed")&&c.genes().growth()==3&&c.genes().resistance()==2&&p.getMainHandItem().getCount()==2,"base seed");
        p.setItemInHand(InteractionHand.MAIN_HAND,filled("minecraft:water",500));c.interact(p,InteractionHand.MAIN_HAND);
        h.assertTrue(c.water()==200&&volume(p.getMainHandItem())==300,"partial hydration");
        p.setItemInHand(InteractionHand.MAIN_HAND,filled("ic2:weed_ex",500));c.interact(p,InteractionHand.MAIN_HAND);
        h.assertTrue(c.weedEx()==100&&volume(p.getMainHandItem())==400,"manual spray");
        var reg=h.getLevel().registryAccess();var copy=(Crop)c.getType().create(c.getBlockPos(),c.getBlockState());
        copy.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,reg,c.saveCustomOnly(reg)));
        h.assertTrue(copy.genes().equals(c.genes())&&copy.water()==200&&copy.weedEx()==100,"field state");
        h.succeed();
    }
    static void monitor(GameTestHelper h){
        var m=put(h,6,2,6,"cropmatron");var c=place(h,3,1,2);
        m.setItem(Farm.BUFFER,stack("fertilizer",3));m.setItem(FLUID,stack("minecraft:water_bucket"));m.setItem(CAN,filled("ic2:weed_ex",1000));m.putEnergy(31);
        h.runAfterDelay(12,()->{
            h.assertTrue(c.nutrition()==90&&c.water()==200&&c.weedEx()>=149,"cropmatron supplies "+c.nutrition()+"/"+c.water()+"/"+c.weedEx());
            h.assertTrue(m.water()==800&&m.tank(1).amount()==850&&m.energy()==0,"liquids and scanner EU");
            expect(h,m,EMPTY,"minecraft:bucket",1);expect(h,m,FILLED,"fluid_cell",1);expect(h,m,Farm.BUFFER,"fertilizer",2);
            h.succeed();
        });
    }
    static void harvester(GameTestHelper h){
        var m=put(h,6,2,6,"crop_harvester");var c=place(h,3,1,2);
        c.plant(new CropCard.Seed(byName("wheat"),7,0,31,31,4),false);
        m.putEnergy(300);
        h.runAfterDelay(12,()->{
            h.assertTrue(c.is("wheat")&&c.stage()==2&&c.genes().gain()==31,"harvest and regrow with genes");
            var out=m.getItem(Farm.BUFFER);h.assertTrue(out.isEmpty()||out.is(Items.WHEAT),"harvester output");
            int scans=m.saveCustomOnly(h.getLevel().registryAccess()).getIntOr("Cursor",0);
            int work=300-scans-m.energy();
            h.assertTrue((scans==1||scans==2)&&work>=0&&work%20==0&&(out.isEmpty()==(work==0)),
                "1 per scan + 20 per drop, scans="+scans+" cost="+work+" stack="+out);
            h.succeed();
        });
    }
    static void reproduction(GameTestHelper h){
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        var c=place(h,3,1,3);var d=place(h,4,1,3);h.setBlock(3,0,4,Blocks.WATER);h.setBlock(3,1,4,Blocks.STONE);
        c.plant(new CropCard.Seed(byName("reed"),3,4,2,3,4),false);
        p.setItemInHand(InteractionHand.MAIN_HAND,stack("crop_stick"));d.interact(p,InteractionHand.MAIN_HAND);
        d.treat(150,false);d.hydrate(200);d.fertilize(true);
        h.assertTrue(d.crossing(),"crossing sticks");
        h.succeedWhen(()->{
            h.assertTrue(d.is("reed")&&!d.crossing(),"spread to one crossing base "+c.isRemoved()+"/"+d.isRemoved()+" "+d.crossing()+" "+d.genes());
            h.assertTrue(d.genes().gain()==2&&d.genes().growth()==4&&d.genes().resistance()==3,"spread inherited stats");
        });
    }
    static void redstone(GameTestHelper h){
        var c=place(h,4,1,3);
        c.plant(new CropCard.Seed(byName("redwheat"),7,1,1,1,4),false);
        var w=h.getLevel();
        h.assertTrue(w.getSignal(c.getBlockPos(),Direction.SOUTH)==15&&c.getBlockState().getLightEmission()==7,"ripe redwheat");
        c.harvest();h.assertTrue(c.stage()==2&&w.getSignal(c.getBlockPos(),Direction.SOUTH)==0,"harvest signal");
        h.succeed();
    }
    static void metal(GameTestHelper h){
        var a=place(h,2,2,2);var b=place(h,5,2,5);
        h.setBlock(2,0,2,Blocks.IRON_BLOCK);h.setBlock(5,0,5,Blocks.GOLD_BLOCK);
        var seed=new CropCard.Seed(byName("ferru"),3,0,0,31,4);
        for(var c:List.of(a,b)){c.plant(seed,false);c.fertilize(false);c.hydrate(200);}
        h.runAfterDelay(1120,()->{
            h.assertTrue(a.points()>0&&b.points()==0,"metal roots match iron only "+a.points()+"/"+b.points());h.succeed();
        });
    }
}
