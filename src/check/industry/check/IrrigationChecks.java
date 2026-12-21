package industry.check;

import industry.ic2.*;
import industry.buildcraft.*;
import static industry.ic2.Stacks.*;
import static industry.check.FactoryChecks.*;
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
import net.minecraft.world.level.GameType;

final class IrrigationChecks {
    static void shard(GameTestHelper h){
        var field=CropChecks.place(h,4,1,3);
        h.assertTrue(field.plant(new CropCard.Seed(CropCard.byName("reed"),3,0,0,31,4),false),"plant a mature crop");
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        p.setItemInHand(MAIN_HAND,Shard.create("minecraft:water",500));
        field.interact(p,MAIN_HAND);
        h.assertTrue(Shard.volume(p.getMainHandItem())==300&&field.water()==200&&field.stage()==3,"partial treatment");
        field.interact(p,MAIN_HAND);
        h.assertTrue(Shard.volume(p.getMainHandItem())==300&&field.water()==200,"already wet");
        var spray=Shard.create("ic2:weed_ex",73);
        p.setItemInHand(OFF_HAND,spray);
        field.interact(p,OFF_HAND);
        h.assertTrue(field.weedEx()==73&&p.getOffhandItem().isEmpty(),"empty shards disappear");
        p.setItemInHand(OFF_HAND,Shard.create("ic2:weed_ex",122));
        field.interact(p,OFF_HAND);
        h.assertTrue(field.weedEx()==100&&Shard.volume(p.getOffhandItem())==95,"spray limit");
        p.setItemInHand(OFF_HAND,Shard.create("buildcraft:oil",443));
        field.interact(p,OFF_HAND);
        h.assertTrue(field.stage()==3&&Shard.volume(p.getOffhandItem())==443,"wrong fluid");
        h.succeed();
    }
}
