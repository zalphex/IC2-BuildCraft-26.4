package industry.check;

import industry.ic2.*;
import static industry.ic2.IndustrialMachine.*;
import static industry.check.IndustrialChecks.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.*;

final class FurnaceExperienceChecks {
    private static void tick(GameTestHelper h,IndustrialMachine m){
        m.putEnergy(m.energyCapacity());
        Machine.tick(h.getLevel(),m.getBlockPos(),m.getBlockState(),m);
    }

    private static void reload(GameTestHelper h,IndustrialMachine m,boolean hot){
        var reg=h.getLevel().registryAccess();
        var data=m.saveCustomOnly(reg);
        if(hot)data.putInt("Heat",10000);
        m.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,reg,data));
    }

    private static void claim(GameTestHelper h,IndustrialMachine m,double expected){
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        p.setPos(Vec3.atCenterOf(m.getBlockPos()));
        var menu=FactoryMenu.open(1,p.getInventory(),m);
        int button=0;
        while(button<menu.buttons.size()&&!menu.buttons.get(button).key().equals("xp"))button++;
        double preview=menu.data.decimal(Readings.DETAIL);
        h.assertTrue(Math.abs(preview-expected)<0.00001,m.id+" pending XP "+preview+" expected "+expected);
        int start=p.totalExperience;
        h.assertTrue(menu.clickMenuButton(p,button),m.id+" XP button");
        int given=p.totalExperience-start;
        h.assertTrue(given>=Math.floor(expected)&&given<=Math.ceil(expected),m.id+" awarded "+given+" expected "+expected);
        h.assertTrue(menu.data.decimal(Readings.DETAIL)==0,m.id+" stale fractional XP");
        menu.clickMenuButton(p,button);
        h.assertTrue(p.totalExperience==start+given,m.id+" claimed twice");
        menu.removed(p);
    }

    private static void batch(GameTestHelper h,IndustrialMachine m,ItemStack input,int count){
        m.setItem(INPUT,input);
        for(int i=0;i<10&&!m.getItem(INPUT).isEmpty();i++)tick(h,m);
        h.assertTrue(m.getItem(INPUT).isEmpty()&&m.removeItem(OUT,64).getCount()==count,"automatic extraction "+count);
    }

    static void run(GameTestHelper h){
        var eu=put(h,1,1,1,"electric_furnace");
        eu.setItem(UPGRADE,stack("overclocker_upgrade",14));
        tick(h,eu);
        batch(h,eu,stack("iron_dust",5),5);
        reload(h,eu,false);
        batch(h,eu,stack("iron_dust",5),5);
        claim(h,eu,7); // 10 * 0.7f must not truncate to six.
        batch(h,eu,new ItemStack(Items.RAW_IRON,10),10);
        batch(h,eu,new ItemStack(Items.COBBLESTONE,10),10);
        claim(h,eu,8);
        batch(h,eu,new ItemStack(Items.COBBLESTONE),1);
        claim(h,eu,.1);
        reload(h,eu,false);
        claim(h,eu,0);
        batch(h,eu,new ItemStack(Items.STRUCTURE_VOID,2),2);
        claim(h,eu,0);

        var iron=put(h,3,1,1,"iron_furnace");
        iron.setItem(INPUT,new ItemStack(Items.RAW_GOLD,2));
        iron.setItem(FUEL,new ItemStack(Items.COAL));
        iron.setItem(OUT,new ItemStack(Items.GOLD_INGOT,64));
        for(int i=0;i<iron.duration();i++)tick(h,iron);
        claim(h,iron,0);
        iron.removeItem(OUT,64);
        for(int i=0;i<iron.duration();i++)tick(h,iron);
        claim(h,iron,1);
        for(int i=0;i<iron.duration();i++)tick(h,iron);
        var box=new AABB(iron.getBlockPos());
        h.setBlock(3,1,1,Blocks.AIR);
        var orbs=h.getLevel().getEntitiesOfClass(ExperienceOrb.class,box);
        h.assertTrue(orbs.size()==1&&orbs.getFirst().getValue()==1,"only unclaimed XP drops on break");

        var dual=put(h,5,1,1,"induction_furnace");
        reload(h,dual,true);
        dual.setItem(INPUT,new ItemStack(Items.RAW_GOLD));
        dual.setItem(SECOND,new ItemStack(Items.RAW_GOLD));
        for(int i=0;i<15;i++)tick(h,dual);
        expect(h,dual,OUT,"minecraft:gold_ingot",1);
        expect(h,dual,OUT+1,"minecraft:gold_ingot",1);
        claim(h,dual,2);
        h.succeed();
    }

    static void foreign(GameTestHelper h,ItemStack input){
        var eu=put(h,1,1,1,"electric_furnace");
        eu.setItem(UPGRADE,stack("overclocker_upgrade",14));
        tick(h,eu);
        batch(h,eu,input.copyWithCount(4),12);
        claim(h,eu,3); // Four operations at 0.75 each, even if the preferred output is replaced.
    }
}
