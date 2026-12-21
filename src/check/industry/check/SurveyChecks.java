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
import static net.minecraft.core.Direction.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;

final class SurveyChecks {
    static Marker mark(GameTestHelper h,int x,int y,int z,boolean path){
        h.setBlock(new BlockPos(x,y-1,z),Blocks.STONE);
        var m=(Marker)bc(h,x,y,z,path?"path_marker":"landmark",UP);
        m.placed(null,ItemStack.EMPTY);return m;
    }
    static void bounds(GameTestHelper h){
        var m=mark(h,2,2,2,false);var a=m.getBlockPos();
        mark(h,2,2,6,false);mark(h,8,2,2,false);
        var s=Survey.get(h.getLevel());s.manual(a);
        h.assertTrue(m.bounds().equals(new Area(a,a.offset(6,0,4)))&&m.chain().axes().size()==2,"an L selects the whole rectangle");
        var fourth=mark(h,8,2,6,false);h.assertTrue(fourth.chain()==m.chain()&&m.chain().points().size()==4,"fourth corner");
        var map=SurveyTool.survey(bs("map_location"),h.getLevel(),a,UP);
        h.assertTrue(m.bounds().equals(SurveyTool.bounds(map))&&map.getMaxStackSize()==1,"area on a location map");
        var saved=new Survey(s.save());
        h.assertTrue(saved.chain(a).box().equals(m.bounds())&&saved.chain(a).points().size()==4,"persist bounds");
        var coords=m.chain().points();m.take();
        h.assertTrue(coords.stream().allMatch(p->s.chain(p)==null&&h.getLevel().isEmptyBlock(p)),"all markers collected");
        h.succeed();
    }
    static void path(GameTestHelper h){
        var m=mark(h,3,2,2,true);var a=m.getBlockPos();
        var b=mark(h,6,2,3,true).getBlockPos();var c=mark(h,4,4,7,true).getBlockPos();
        var s=Survey.get(h.getLevel());
        h.assertTrue(s.connect(a,b)&&s.connect(b,c)&&s.connect(c,a)&&!s.connect(c,b),"closed triangular path");
        h.assertTrue(m.route().equals(List.of(a,b,c,a)),"traversal order");
        s.reverse(a);var reversed=List.of(c,b,a,c);
        var saved=new Survey(s.save());var card=SurveyTool.survey(bs("map_location"),h.getLevel(),a,SOUTH);
        h.assertTrue(SurveyTool.kind(card).equals("path_repeating")&&SurveyTool.route(card).equals(reversed)&&saved.chain(a).route().equals(reversed),"path map and save");
        s.remove(a);h.assertTrue(s.chain(b)!=null&&!s.chain(b).loop()&&s.chain(b).route().equals(List.of(c,b)),"cut route");
        SurveyTool.clear(card);h.assertTrue(card.getMaxStackSize()==16&&SurveyTool.kind(card).isEmpty()&&SurveyTool.route(card).isEmpty(),"clear map");
        h.succeed();
    }
    static void connector(GameTestHelper h){
        var s=new Survey();var a=new BlockPos(0,-29,-6);var b=a.east(8);var c=a.east(5);
        s.add(a,false);s.add(b,false);s.add(c,false);
        h.assertTrue(!s.valid(a,b)&&s.valid(a,c),"intervening marker");
        var eye=Vec3.atCenterOf(a.east(2).north(2));
        var selected=s.aim(eye,new Vec3(0,0,1));
        h.assertTrue(selected!=null&&s.connect(selected.a(),selected.b())&&s.chain(a)==s.chain(c),"connector ray");
        s.signal(c,true);s=new Survey(s.save());
        h.assertTrue(s.powered().contains(c)&&s.chain(a).box().width()==6,"redstone signal saved");
        var user=h.makeMockPlayer(GameType.SURVIVAL);
        var hand=InteractionHand.MAIN_HAND;var stack=bs("map_location",4);user.setItemInHand(hand,stack);
        var p=h.absolutePos(new BlockPos(2,2,2));var hit=new BlockHitResult(Vec3.atCenterOf(p),UP,p,false);
        h.assertTrue(stack.getItem().onItemUseFirst(stack,new UseOnContext(user,hand,hit)).consumesAction()&&stack.getCount()==3,"split one map");
        boolean found=false;
        for(int i=0;i<user.getInventory().getContainerSize();i++){
            var item=user.getInventory().getItem(i);
            if(!item.isEmpty()&&SurveyTool.kind(item).equals("spot")&&data(item).getLongOr("Point",0)==p.asLong())found=true;
        }
        h.assertTrue(found,"kept the filled card");h.succeed();
    }
    static void volume(GameTestHelper h){
        var r=new Regions();var a=h.absolutePos(new BlockPos(2,2,2));var b=a.offset(4,2,3);
        var id=UUID.randomUUID();var v=r.add(a);
        h.assertTrue(v!=null&&r.add(a)==null&&v.start(id,a,1.5),"one editor");
        var eye=Vec3.atCenterOf(b.north(2));var look=new Vec3(0,0,1);
        v.move(id,eye,look,h.getLevel());
        h.assertTrue(v.area().equals(new Area(a,b))&&!v.start(UUID.randomUUID(),b,1.5),"locked edit");
        var saved=new Regions(r.save());v=saved.editingBy(id);
        h.assertTrue(v!=null&&v.finish(id,true)&&v.area().equals(new Area(a,a)),"restore before resize");
        v.start(id,a,1.5);v.move(id,eye,look,h.getLevel());v.finish(id,false);
        var corner=Vec3.atLowerCornerOf(b.offset(1,1,1));
        var slot=saved.select(corner.add(-1,0,0),corner.add(1,0,0));
        h.assertTrue(slot!=null&&slot.slot()==7&&slot.box().install(7)&&!v.install(0),"one planner regardless of slot");
        var f=bc(h,1,2,2,"filler",WEST);
        h.assertTrue(v.acquire(f,true,true)&&!v.detach()&&!v.start(id,a,2)&&!saved.remove(v),"reserve for filler");
        var copy=new Regions(saved.save());var restored=copy.at(b);
        h.assertTrue(restored.writing()&&restored.reserved()&&restored.usedBy(f.getBlockPos()),"persist machine lock");
        restored.release(f.getBlockPos());h.assertTrue(restored.detach()&&copy.remove(restored),"release lock");
        h.succeed();
    }
}
