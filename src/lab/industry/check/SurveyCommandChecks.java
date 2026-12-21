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

import java.util.concurrent.atomic.AtomicReference;

final class SurveyCommandChecks {
    static void survey(GameTestHelper h){
        var w=h.getLevel();var parent=w.getServer();var before=DropSurvey.values(w);
        var original=parent.getLevel(w.dimension());var done=new AtomicReference<DropSurvey.Summary>();
        var abort=new AtomicReference<DropSurvey.Summary>();
        h.assertTrue(DropSurvey.start(w,128,true,abort::set),"start interruptible calibration");
        h.runAfterDelay(3,()->{
            h.assertTrue(DropSurvey.cancel(w),"cancel during generation");
            h.assertTrue(!DropSurvey.reset(w),"avoid reset during cleanup");
        });
        h.assertTrue(!DropSurvey.start(w,1,false,null),"reject second survey");
        var machine=put(h,1,1,1,"electric_furnace");
        machine.setItem(INPUT,new ItemStack(Items.RAW_COPPER));machine.putEnergy(800);
        h.succeedWhen(()->{
            if(abort.get()==null)h.fail("finishing cancelled generation");
            h.assertTrue(abort.get().cancelled()&&abort.get().error().isEmpty()&&abort.get().areas()<128&&
                before.equals(DropSurvey.values(w)),"no changes from a cancelled scan");
            if(done.get()==null&&DropSurvey.status(w)==null)
                h.assertTrue(DropSurvey.start(w,2,false,done::set),"start isolated sample after cancellation");
            var result=done.get();
            if(result==null)h.fail("survey not completed yet");
            h.assertTrue(result.error().isEmpty()||result.error().startsWith("No cobblestone"),"world survey failed "+result);
            h.assertTrue(!result.cancelled()&&result.areas()==2&&result.blocks()>0&&result.materials()>0,"estimated materials "+result);
            h.assertTrue(before.equals(DropSurvey.values(w))&&original==w&&parent.getLevel(w.dimension())==w&&DropSurvey.status(w)==null,"no state leak");
            expect(h,machine,OUT,"minecraft:copper_ingot",1);
        });
    }
}
