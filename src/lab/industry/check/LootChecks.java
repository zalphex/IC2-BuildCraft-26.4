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


import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.parameters.*;
import net.minecraft.world.phys.Vec3;

final class LootChecks {
    static final String[] CHESTS={"abandoned_mineshaft","desert_pyramid","end_city_treasure","igloo_chest","jungle_temple",
        "nether_bridge","simple_dungeon","spawn_bonus_chest","stronghold_corridor","stronghold_crossing","stronghold_library",
        "village/village_weaponsmith","village/village_toolsmith","village/village_armorer","ancient_city","buried_treasure"};
    static void chests(GameTestHelper h){
        var level=h.getLevel();var manager=level.getServer().reloadableRegistries();
        var params=new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN,Vec3.atCenterOf(h.absolutePos(BlockPos.ZERO))).create(LootContextParamSets.CHEST);
        for(int i=0;i<CHESTS.length;i++){
            String chest=CHESTS[i];var target=Identifier.parse("minecraft:chests/"+chest);
            var vanilla=manager.getLootTable(ResourceKey.create(Registries.LOOT_TABLE,target));
            var extra=manager.getLootTable(ResourceKey.create(Registries.LOOT_TABLE,Identifier.parse("ic2:chests/"+chest)));
            boolean changed=i<12;
            h.assertTrue(vanilla!=LootTable.EMPTY&&changed==(extra!=LootTable.EMPTY),"loaded tables "+chest);
            int added=0,copper=0;
            for(int n=1;n<=128;n++){
                long seed=n*0x12d68789abcdefL+i;
                var context=new LootContext.Builder(params).withOptionalRandomSeed(seed).withQueriedLootTableId(target).create(Optional.empty());
                var expected=new ArrayList<ItemStack>();
                var sink=LootTable.createStackSplitter(level,expected::add);
                vanilla.getRandomItemsRaw(context,sink);
                int start=expected.size();
                if(changed)extra.getRandomItemsRaw(context,sink);
                var actual=vanilla.getRandomItems(params,seed);
                h.assertTrue(actual.size()==expected.size(),"no missing or duplicate pool "+chest+" #"+n+" "+actual.size()+"/"+expected.size());
                for(int j=0;j<actual.size();j++){
                    var item=actual.get(j);
                    h.assertTrue(ItemStack.matches(item,expected.get(j)),"loot sequence "+chest+" #"+n);
                    if(j>=start){
                        if(item.is(Items.COPPER_INGOT))copper++;
                        else h.assertTrue(Stacks.id(item).startsWith("ic2:"),"all added loot belongs to IC2 except copper");
                        added++;
                    }
                }
            }
            h.assertTrue(changed==(added>0),"additional items in "+chest);
            if(chest.equals("spawn_bonus_chest"))h.assertTrue(added>=75&&added<=123&&copper==0,"treetap weight 8/10 "+added);
            else h.assertTrue(changed==(copper>0),"vanilla copper only in matching chests "+chest);
        }
        h.succeed();
    }
}
