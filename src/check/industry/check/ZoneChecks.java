package industry.check;

import industry.ic2.*;
import industry.buildcraft.*;
import static industry.check.FactoryChecks.*;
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

import static industry.check.BlueprintChecks.*;
import static net.minecraft.core.Direction.*;

final class ZoneChecks {
    static void regions(GameTestHelper h){
        var rng=new Random(234789301L);var reference=new Zone();var zone=new Zone();var client=new Zone();
        for(int i=0;i<384;i++){
            int x=rng.nextInt(175)-93,z=rng.nextInt(168)-85;
            int x1=x+rng.nextInt(132)-66,z1=z+rng.nextInt(120)-60;
            boolean add=rng.nextBoolean();
            zone.rect(x,z,x1,z1,add);
            for(int j=Math.min(z,z1);j<Math.max(z,z1);j++)for(int k=Math.min(x,x1);k<Math.max(x,x1);k++)reference.set(k,j,add);
            h.assertTrue(zone.count()==reference.count()&&Arrays.equals(zone.data(),reference.data()),"64-bit rectangle changed raster on "+i);
            int cx=rng.nextInt(31)-15,cz=rng.nextInt(31)-15;
            var delta=zone.changes(client,cx-8,cz-8,cx+9,cz+9);
            client.patch(delta);
            h.assertTrue(zone.changes(client,cx-8,cz-8,cx+9,cz+9).length==0,"stable viewport "+i);
            for(int j=0;j<52;j++){
                int a=rng.nextInt(369)-184,b=rng.nextInt(369)-184;
                boolean inside=(a>>4)>=cx-8&&(a>>4)<=cx+9&&(b>>4)>=cz-8&&(b>>4)<=cz+9;
                h.assertTrue(client.get(a,b)==(inside&&reference.get(a,b)),"clipping "+i+" at "+a+","+b);
            }
        }
        h.succeed();
    }
    static void viewport(GameTestHelper h){
        var p=(ZonePlanner)bc(h,3,2,3,"zone_planner");
        for(int z=0;z<4;z++)for(int x=0;x<5;x++)
            h.assertTrue(p.paint(2,x*512,z*512,x*512+512,z*512+512,true),"fill 20,480 chunks");
        var a=new Zone();var b=new Zone();var layer=p.layer(2);
        h.assertTrue(layer.chunks()==20480&&layer.count()==5242880,"large selection");
        var start=layer.changes(a,0,0,17,17);
        h.assertTrue(start.length==18*18*5,"only visible islands");a.patch(start);
        b.patch(layer.changes(b,32,32,49,49));
        int undo=p.revision();p.paint(2,27,6,28,7,true);
        h.assertTrue(p.revision()==undo,"no redundant updates");
        p.paint(2,27,6,28,7,false);
        var edit=layer.changes(a,0,0,17,17);
        h.assertTrue(edit.length==5&&layer.changes(b,32,32,49,49).length==0,"40 bytes for visible viewer, zero for remote");
        a.patch(edit);
        h.assertTrue(!a.get(27,6)&&a.count()==18*18*256-1,"single cell erase");
        p.paint(2,16,0,32,16,false);
        var drop=layer.changes(a,0,0,17,17);a.patch(drop);
        h.assertTrue(drop.length==5&&a.chunks()==323&&a.count()==323*256,"remove last cell of visible island");
        for(int x=0;x<3;x++)h.assertTrue(p.paint(1,x*512,0,x*512+512,512,true),"reserve capacity");
        int before=p.layer(1).count();
        h.assertTrue(!p.paint(1,1510,0,1990,512,true)&&p.layer(1).count()==before,"reject whole edit if limit exceeded");
        h.assertTrue(!p.getUpdateTag(h.getLevel().registryAccess()).contains("Zones"),"unopened planners must never send full layers");
        var saved=(ZonePlanner)restore(h,p);
        h.assertTrue(Arrays.equals(layer.data(),saved.layer(2).data())&&Arrays.equals(p.layer(1).data(),saved.layer(1).data()),"complete map persists");
        h.succeed();
    }
    static void map(GameTestHelper h){
        var zone=new Zone();zone.rect(-31,-22,35,15,true);zone.rect(-19,-8,3,7,false);
        var copy=new Zone(zone.data()).shift(171,-162);
        h.assertTrue(zone.count()==66*37-22*15&&copy.count()==zone.count(),"area and cuts "+zone.count());
        for(int x=-40;x<=43;x++)for(int z=-27;z<20;z++)
            h.assertTrue(zone.get(x,z)==copy.get(x+171,z-162),"offset "+x+" "+z);
        h.assertTrue(zone.distanceSquared(BlockPos.ZERO)==9,"nearest edge");
        for(int i=0;i<100;i++){
            var point=zone.random(h.getLevel().getRandom());h.assertTrue(zone.get(point.getX(),point.getZ()),"random membership");
        }
        var card=ZonePlanner.card(bs("map_location",4),zone);
        h.assertTrue(SurveyTool.kind(card).equals("zone")&&card.getCount()==1&&card.getMaxStackSize()==1&&
            Arrays.equals(zone.data(),ZonePlanner.zone(card).data()),"map location");
        SurveyTool.clear(card);h.assertTrue(ZonePlanner.zone(card)==null&&card.getMaxStackSize()==16,"erase map");
        var w=h.getLevel();var cell=p(h,4,2,4);
        w.setBlockAndUpdate(cell,Blocks.GOLD_BLOCK.defaultBlockState());
        var tile=ZoneMap.tile(w.getChunkAt(cell),cell.getY(),39);int k=(cell.getX()&15)+16*(cell.getZ()&15);
        h.assertTrue(tile.y(k)==cell.getY()&&tile.color(k)==Blocks.GOLD_BLOCK.defaultBlockState().getMapColor(w,cell).id,"column height and map colour");
        h.succeed();
    }
    static void write(GameTestHelper h){
        var a=(ZonePlanner)bc(h,3,1,3,"zone_planner");var b=(ZonePlanner)bc(h,7,1,5,"zone_planner");
        h.assertTrue(a.paint(14,-12,-12,16,16,true)&&a.paint(14,3,5,8,7,false)&&a.paint(0,0,0,3,4,true),"layers");
        h.assertTrue(!a.paint(-1,0,0,1,1,true)&&!a.paint(4,0,0,1600,20,true),"reject invalid edits");
        a.setItem(19,bs("red_paintbrush"));a.setItem(20,bs("map_location"));
        h.runAfterDelay(98,()->{
            var restored=(ZonePlanner)restore(h,a);var d=new Readings(54);restored.readings(d);
            h.assertTrue(d.val(Readings.B)>90&&d.val(Readings.B)<105&&restored.layer(0).count()==12&&
                restored.layer(14).count()==28*28-10,"resume progress");
        });
        h.runAfterDelay(206,()->{
            var item=a.removeItem(21,1);var plan=ZonePlanner.zone(item);
            h.assertTrue(plan!=null&&plan.count()==774&&plan.get(a.getBlockPos().getX(),a.getBlockPos().getZ()),"write absolute zone");
            h.assertTrue(!a.getItem(19).isEmpty()&&a.getItem(20).isEmpty()&&b.canPlaceItem(17,item),"write inventory");
            b.setItem(16,bs("blue_paintbrush"));b.setItem(17,item);
            b.setItem(19,bs("blue_paintbrush"));b.setItem(20,bs("map_location"));
        });
        h.runAfterDelay(412,()->{
            var plan=b.layer(11);
            h.assertTrue(plan.count()==774&&plan.get(-4,-2)&&!plan.get(0,3)&&b.getItem(18).is(BuildCraft.item("map_location")),"read relative to another planner");
            h.assertTrue(b.getItem(21).isEmpty()&&b.getItem(17).isEmpty()&&!b.getItem(16).isEmpty(),"load takes priority");
        });
        h.runAfterDelay(616,()->{
            var from=a.layer(14).shift(a.getBlockPos().getX(),a.getBlockPos().getZ());var to=ZonePlanner.zone(b.getItem(21));
            h.assertTrue(to!=null&&Arrays.equals(from.data(),to.data()),"same absolute coordinates across two machines");
            h.succeed();
        });
    }
}
