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


import io.netty.buffer.Unpooled;
import io.netty.buffer.ByteBufUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.crafting.*;

final class RecipeWireChecks {
    static int check(GameTestHelper h,RecipeHolder<?> entry){
        var registry=h.getLevel().registryAccess();
        var out=new RegistryFriendlyByteBuf(Unpooled.buffer(),registry);
        var again=new RegistryFriendlyByteBuf(Unpooled.buffer(),registry);
        try{
            RecipeHolder.STREAM_CODEC.encode(out,entry);
            int size=out.readableBytes();
            var decoded=RecipeHolder.STREAM_CODEC.decode(out);
            h.assertTrue(decoded.id().equals(entry.id())&&decoded.value().getType()==entry.value().getType()&&
                out.readableBytes()==0&&decoded.value().isSpecial()&&decoded.value().display().isEmpty(),
                "invalid recipe metadata "+entry.id());
            RecipeHolder.STREAM_CODEC.encode(again,decoded);
            out.readerIndex(0);
            h.assertTrue(ByteBufUtil.equals(out,again),"unstable data "+entry.id());
            return size;
        }finally{out.release();again.release();}
    }
    static void industrial(GameTestHelper h){
        var expected=new HashMap<String,Integer>();
        for(var row:Content.rows(Content.class,IC2Profile.classic()?"ic2-processing-classic.tsv":"ic2-processing.tsv")){
            var key=String.join("/",row[0],row[1],row[3],row[4],row[5],row[6],row[7],row[8],row[9]);
            expected.merge(key,1,Integer::sum);
        }
        int n=0,bytes=0;
        for(var holder:Processing.rows(h.getLevel().recipeAccess().recipeMap())){
            bytes+=check(h,holder);n++;
            var rule=holder.value();
            var key=String.join("/",rule.machine(),""+rule.count(),RecipeAudit.targets(rule.results().stream().map(ItemStackTemplate::create).toList()),
                ""+rule.duration(),""+rule.fluid(),""+rule.heat(),""+rule.hardness(),rule.exact()?"1":"0",rule.different()?"1":"0");
            expected.merge(key,-1,Integer::sum);
        }
        expected.values().removeIf(x->x==0);
        h.assertTrue(expected.isEmpty(),"recipe amounts changed "+expected);
        System.out.println("IC2_PRODUCTION_SYNC "+n+" recipes, "+bytes+" bytes");
        h.succeed();
    }
}
