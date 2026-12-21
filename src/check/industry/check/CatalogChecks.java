package industry.check;

import industry.ic2.Stacks;
import industry.buildcraft.*;
import java.util.*;
import net.minecraft.core.registries.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;

final class CatalogChecks {
    static void tabs(GameTestHelper h){
        h.assertTrue(BuiltInRegistries.ITEM.getOptional(BuildCraft.key("facade")).isEmpty(),"removed item registered");
        h.assertTrue(BuiltInRegistries.CREATIVE_MODE_TAB.getOptional(BuildCraft.key("facades")).isEmpty(),"removed tab registered");
        h.assertTrue(!Mounts.valid("facade"),"removed attachment accepted");
        var reg=h.getLevel().registryAccess();var tab=reg.lookupOrThrow(Registries.CREATIVE_MODE_TAB);
        CreativeModeTabs.tryRebuildTabContents(h.getLevel().enabledFeatures(),false,reg);
        var count=new HashMap<String,Integer>();
        var kinds=new HashSet<String>();
        for(String name:List.of("equipment","pipes","plugs")){
            var contents=tab.getOrThrow(ResourceKey.create(Registries.CREATIVE_MODE_TAB,BuildCraft.key(name))).value().getDisplayItems();
            count.put(name,contents.size());
            for(var stack:contents){
                String id=Stacks.path(stack);
                h.assertTrue(kinds.add(id),"item repeated across tabs "+id);
                if(id.equals("stone_transport_pipe"))h.assertTrue(name.equals("pipes"),name);
                if(id.equals("red_wire")||id.equals("basic_gate")||id.equals("clear_lens"))h.assertTrue(name.equals("plugs"),id);
                if(id.equals("assembly_table")||id.equals("filtered_buffer"))h.assertTrue(name.equals("equipment"),id);
            }
        }
        h.assertTrue(count.get("pipes")== (Settings.rfPipes()?46:37)&&count.get("plugs")==80,"tabs "+count);
        System.out.println("BC_CREATIVE "+count);
        h.succeed();
    }
}
