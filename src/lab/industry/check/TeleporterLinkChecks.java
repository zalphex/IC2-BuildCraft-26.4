package industry.check;

import industry.ic2.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import static industry.check.IndustrialChecks.*;

final class TeleporterLinkChecks {
    static void links(GameTestHelper h){
        var w=h.getLevel();
        var a=(Teleporter)put(h,2,1,2,"teleporter");
        var b=(Teleporter)put(h,8,1,2,"teleporter");
        var c=(Teleporter)put(h,2,1,8,"teleporter");
        var remote=stack("frequency_transmitter");
        a.connect(w,null,remote);
        b.connect(w,null,remote);
        c.connect(w,null,remote);
        b.connect(w,null,remote);
        h.assertTrue(a.target().equals(c.getBlockPos())&&b.target().equals(a.getBlockPos()),"repeated link must not reassign the reverse path");
        Teleporter.clear(remote,null);
        h.assertTrue(!Stacks.data(remote).contains("ic2_target")&&b.comparator()==15,"clearing remote retains pad links");
        h.setBlock(new BlockPos(2,1,2),Blocks.AIR);
        h.setBlock(new BlockPos(9,1,2),Blocks.REDSTONE_BLOCK);
        var item=h.spawnItem(Items.DIAMOND,new Vec3(8.5,2.1,2.5));
        item.setDeltaMovement(Vec3.ZERO);
        h.runAfterDelay(5,()->{
            h.assertTrue(b.target()==null&&b.comparator()==0&&!b.running(),"missing destination retired even without a battery");
            h.assertTrue(item.isAlive()&&Math.abs(item.getX()-b.getBlockPos().getX()-.5)<1,"cargo left on source");
            h.succeed();
        });
    }
}
