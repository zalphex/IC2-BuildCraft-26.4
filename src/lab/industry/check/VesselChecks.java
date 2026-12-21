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

final class VesselChecks {
    static void partial(GameTestHelper h){
        var b=put(h,1,1,2,"fluid_bottler");
        b.tank(0).fill("minecraft:water",333,true);
        b.setItem(SECOND,IndustrialChecks.stack("fluid_cell",2));b.putEnergy(400);
        var full=put(h,4,1,3,"fluid_bottler");
        full.tank(0).fill("minecraft:water",7670,true);
        full.setItem(INPUT,Stacks.filled("minecraft:water",500));full.putEnergy(200);
        h.runAfterDelay(6,()->{
            h.assertTrue(b.energy()==400&&b.tank(0).amount()==333&&volume(b.getItem(SECOND))==0,"never multiply partial fills across a stack");
            h.assertTrue(full.energy()==200&&full.tank(0).amount()==7670&&volume(full.getItem(INPUT))==500,"drain must fit in full");
            b.removeItem(SECOND,1);full.tank(0).drain(170,true);
        });
        h.runAfterDelay(110,()->{
            h.assertTrue(volume(b.getItem(SECOND))==333&&b.tank(0).amount()==0&&b.getItem(OUT).isEmpty(),"partial fill stays");
            h.assertTrue(volume(full.getItem(OUT))==0&&full.tank(0).amount()==8000&&full.getItem(INPUT).isEmpty(),"drained when space available");
            b.tank(0).fill("minecraft:water",700,true);
        });
        h.runAfterDelay(215,()->{
            h.assertTrue(volume(b.getItem(OUT))==1000&&b.getItem(SECOND).isEmpty()&&b.tank(0).amount()==33,"remainder left in tank");
            h.succeed();
        });
    }
    static void enrichment(GameTestHelper h){
        for(int i=1;i<=3;i++){
            var c=put(h,i*2,1,3,"canner");c.putEnergy(800);
            c.action(3,null);c.tank(0).fill("ic2:distilled_water",1000,true);
            c.setItem(INPUT,IndustrialChecks.stack("lapis_dust"));
            c.setItem(SECOND,Stacks.filled(i==1?"minecraft:water":"ic2:coolant",350));
            if(i==3)c.tank(1).fill("ic2:coolant",7651,true);
        }
        h.runAfterDelay(205,()->{
            for(int i=1;i<=3;i++){
                var c=(Canner)h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(i*2,1,3)));
                if(i==1)h.assertTrue(volume(c.getItem(SECOND))==350&&fluid(c.getItem(SECOND)).equals("minecraft:water")
                    &&c.tank(1).available("ic2:coolant")==1000&&c.getItem(OUT).isEmpty(),"preserve incompatible liquid");
                if(i==2)h.assertTrue(c.getItem(SECOND).isEmpty()&&volume(c.getItem(OUT))==1000
                    &&c.tank(1).available("ic2:coolant")==350&&c.energy()==0,"650 to cell and 350 to tank");
                if(i==3)h.assertTrue(c.energy()==800&&c.tank(0).amount()==1000&&c.tank(1).amount()==7651
                    &&volume(c.getItem(SECOND))==350,"no partial transaction when one mB short");
            }
            h.succeed();
        });
    }
}
