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
import static industry.buildcraft.Station.MJ;
import static industry.buildcraft.ShapePlan.Kind.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.GameType;
import net.minecraft.world.InteractionHand;

final class FillerChecks {
    static int cells(ShapePlan p,Area area){
        int count=0;var mask=p.compile(area);
        for(int x=0;x<area.width();x++)for(int y=0;y<area.height();y++)for(int z=0;z<area.depth();z++)if(mask.at(x,y,z))count++;
        return count;
    }
    static void masks(GameTestHelper h){
        var b=new Area(BlockPos.ZERO,new BlockPos(4,4,4));
        int[] counts={0,0,125,98,44,35,75};
        for(int i=0;i<counts.length;i++)h.assertTrue(cells(new ShapePlan(ShapePlan.Kind.values()[i]),b)==counts[i],"mask "+i);
        var big=new Area(BlockPos.ZERO,new BlockPos(10,8,12));
        for(var kind:ShapePlan.Kind.values()){
            if(kind==NONE||kind==CLEAR||kind==FILL)continue;
            var plan=new ShapePlan(kind);
            int n=cells(plan,big);
            h.assertTrue(n>0&&n<big.volume()&&cells(plan.invert(),big)+n==big.volume(),"shape and inverse "+kind+" "+n);
            for(int i=0;i<kind.options().size();i++)for(int j=0;j<kind.options().get(i).count();j++){
                var test=plan.change(i,j);
                h.assertTrue(test.equals(ShapePlan.decode(test.encode()))&&test.invert().equals(ShapePlan.read(test.invert().tag())),"roundtrip "+test);
                h.assertTrue(cells(test,big)>0,"empty "+test);
            }
        }
        h.assertTrue(cells(new ShapePlan(SPHERE),b)==81,"ellipsoid");
        h.assertTrue(cells(new ShapePlan(SQUARE),b)==80&&cells(new ShapePlan(SQUARE).change(1,0),b)==125,"hollow and inner");
        var p=new ShapePlan(STAIRS).change(0,1).change(1,3).compile(b);
        h.assertTrue(p.at(0,4,4)&&!p.at(0,0,4)&&p.at(0,0,0),"direction");
        h.succeed();
    }
    static Filler setup(GameTestHelper h){
        var m=SurveyChecks.mark(h,3,1,3,false);SurveyChecks.mark(h,5,1,3,false);SurveyChecks.mark(h,3,1,5,false);
        Survey.get(h.getLevel()).manual(m.getBlockPos());
        var f=(Filler)bc(h,2,1,3,"filler",WEST);f.placed(null,ItemStack.EMPTY);
        h.assertTrue(f.site()!=null&&f.site().volume()==9&&f.byMarker(),"filler landmarks");return f;
    }
    static void build(GameTestHelper h){
        var f=setup(h);var w=h.getLevel();var box=f.site();
        f.setItem(0,new ItemStack(Items.BRICKS,10));f.configure(new ShapePlan(FILL));
        f.accept(16000*MJ,false);
        h.runAfterDelay(12,()->{
            h.assertTrue(f.done()&&f.getItem(0).getCount()==1,"build "+f.leftToPlace()+" "+f.building().size()+" "+f.getItem(0)+" "+f.micro());
            long expected=16000*MJ;
            for(int i=0;i<9;i++){
                var p=box.at(i);
                h.assertTrue(w.getBlockState(p).is(Blocks.BRICKS),"missing "+p);
                expected-=(long)(Math.sqrt(p.distSqr(f.getBlockPos()))*10*MJ);
            }
            h.assertTrue(expected==f.micro(),"distance cost "+expected+" != "+f.micro());
            f.configure(new ShapePlan(SQUARE));f.action(60,null);long left=f.micro();
            h.runAfterDelay(5,()->{
                h.assertTrue(w.getBlockState(box.at(4)).is(Blocks.BRICKS)&&f.micro()==left,"disable excavation");
                f.action(60,null);
                h.runAfterDelay(10,()->{
                    h.assertTrue(f.done()&&w.isEmptyBlock(box.at(4))&&f.micro()==left-96*MJ,"square and excavation "+f.micro());
                    f.configure(new ShapePlan(CLEAR));
                    h.runAfterDelay(18,()->{
                        h.assertTrue(f.done()&&f.micro()==left-9*96*MJ&&f.getItem(0).getCount()==1,"clear and discard");h.succeed();
                    });
                });
            });
        });
    }
    private static net.minecraft.world.level.storage.ValueInput incoming(GameTestHelper h,net.minecraft.nbt.CompoundTag data){
        return net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,h.getLevel().registryAccess(),data);
    }
    private static int packetBytes(net.minecraft.nbt.CompoundTag tag){
        try{
            var b=new java.io.ByteArrayOutputStream();
            net.minecraft.nbt.NbtIo.write(tag,new java.io.DataOutputStream(b));return b.size();
        }catch(java.io.IOException ex){throw new RuntimeException(ex);}
    }
    static void packets(GameTestHelper h){
        var m=setup(h);var reg=h.getLevel().registryAccess();
        m.setItem(0,new ItemStack(Items.DIRT,11));m.accept(55*MJ,false);m.configure(new ShapePlan(FILL));
        h.runAfterDelay(3,()->{
            var state=m.getBlockState();var w=h.getLevel();
            var remote=(Filler)m.getType().create(m.getBlockPos(),state);
            remote.onDataPacket(null,incoming(h,m.getUpdatePacket().getTag()));
            var full=m.getUpdateTag(reg);
            h.assertTrue(remote.building().size()==9,"initial sync");
            net.minecraft.nbt.CompoundTag progress=null;
            for(int i=0;i<20;i++){
                Machine.tick(w,m.getBlockPos(),m.getBlockState(),m);
                progress=m.getUpdatePacket().getTag();
                h.assertTrue(progress.contains("PaidWork")&&progress.size()==2&&packetBytes(progress)<packetBytes(full)/5,"compact jobs "+progress);
                remote.onDataPacket(null,incoming(h,progress));
                var it=remote.building().iterator();
                for(var job:m.building()){
                    var v=it.next();
                    h.assertTrue(v.pos.equals(job.pos)&&v.paid()==job.paid()&&v.cost()==job.cost()&&
                        ItemStack.isSameItemSameComponents(v.cargo.display(),job.cargo.display()),"client work matches server");
                }
            }
            System.out.println("CONSTRUCTION_SYNC bytes="+packetBytes(full)+" progress="+packetBytes(progress));
            var late=(Filler)m.getType().create(m.getBlockPos(),state);
            late.handleUpdateTag(incoming(h,m.getUpdateTag(reg)));
            h.assertTrue(late.building().size()==9&&late.building().iterator().next().paid()==remote.building().iterator().next().paid(),"late observer");
            m.configure(ShapePlan.NONE);
            remote.onDataPacket(null,incoming(h,m.getUpdatePacket().getTag()));remote.onDataPacket(null,incoming(h,progress));
            h.assertTrue(remote.building().isEmpty()&&remote.plan().equals(ShapePlan.NONE),"cancel and stale delta");
            h.succeed();
        });
    }
    static void refund(GameTestHelper h){
        var f=setup(h);f.setItem(0,new ItemStack(Items.DIRT,11));f.accept(15*MJ,false);f.configure(new ShapePlan(FILL));
        h.runAfterDelay(5,()->{
            h.assertTrue(f.building().size()==9&&f.getItem(0).getCount()==2,"reserve");
            var loaded=(Filler)restore(h,f);
            h.assertTrue(loaded.site().equals(f.site())&&loaded.plan().equals(f.plan())&&loaded.building().size()==9&&
                loaded.micro()+loaded.building().stream().mapToLong(Construction.Job::paid).sum()==15*MJ,"saved work");
            f.configure(ShapePlan.NONE);
            h.assertTrue(f.micro()==15*MJ&&f.getItem(0).getCount()==11&&f.building().isEmpty(),"refund "+f.micro()+" "+f.getItem(0));
            f.configure(new ShapePlan(FILL));
            h.runAfterDelay(3,()->{
                var drops=new ArrayList<ItemStack>();f.addDrops(drops);
                h.assertTrue(drops.stream().mapToInt(ItemStack::getCount).sum()==9,"reserved drops");h.succeed();
            });
        });
    }
    static void planner(GameTestHelper h){
        var world=h.getLevel();var p=h.absolutePos(new BlockPos(3,2,4));
        var player=h.makeMockPlayer(GameType.SURVIVAL);
        var regions=Regions.get(world);var v=regions.add(p);v.install(7);
        player.snapTo(Vec3.atCenterOf(p.south(2)));
        var menu=new PlannerMenu(13,player.getInventory(),v);
        h.assertTrue(menu.clickMenuButton(player,PYRAMID.ordinal())&&menu.clickMenuButton(player,20),"program box");
        var f=(Filler)bc(h,2,2,4,"filler",WEST);f.placed(player,ItemStack.EMPTY);
        h.assertTrue(f.attached()&&v.reserved()&&f.plan().first()==1&&f.plan().kind()==PYRAMID&&!menu.stillValid(player),"adopt and lock");
        f.configure(new ShapePlan(FILL));h.assertTrue(ShapePlan.read(v.plan()).kind()==FILL,"write through");
        f.setItem(2,new ItemStack(Items.STONE));f.accept(16000*MJ,false);
        h.runAfterDelay(5,()->{
            h.assertTrue(world.getBlockState(p).is(Blocks.STONE),"built from addon");
            world.removeBlock(f.getBlockPos(),false);
            h.assertTrue(!v.reserved()&&v.detach()&&regions.remove(v),"release");h.succeed();
        });
    }
    static void gate(GameTestHelper h){
        var f=setup(h);
        var d=(Duct)bc(h,1,1,3,"stone_transport_pipe");
        var g=GateChecks.gate(h,d,UP,"gold_and_diamond_gate");
        var choices=GateMenu.available(g);
        var mode=GateMenu.Pick.doIt(LogicGate.Action.PATTERN,EAST,SPHERE_EIGHTH.ordinal());
        h.assertTrue(choices.contains(mode)&&mode.equals(GateMenu.Pick.decode(mode.code())),"5-bit shape id");
        var r=g.row(0).when(LogicGate.Test.TRUE,DOWN,0).then(LogicGate.Action.PATTERN,EAST,SPHERE_EIGHTH.ordinal());
        r.signals[0]=2;r.signals[1]=UP.ordinal();r.signals[2]=3;
        h.runAfterDelay(4,()->{
            h.assertTrue(f.locked()&&f.plan().equals(new ShapePlan(SPHERE_EIGHTH,2,UP.ordinal(),3,false)),"controlled pattern "+f.plan());
            f.action(2,null);h.assertTrue(f.plan().kind()==SPHERE_EIGHTH,"manual lock");
            r.then(LogicGate.Action.MACHINE_OFF,EAST,0);
            h.runAfterDelay(6,()->{
                h.assertTrue(!f.locked()&&f.control()==1,"gate disabled");
                f.action(2,null);f.setItem(0,new ItemStack(Items.BRICKS,10));f.accept(16000*MJ,false);
                h.runAfterDelay(3,()->{
                    h.assertTrue(f.micro()==16000*MJ&&f.building().isEmpty(),"paused by gate");
                    r.then(LogicGate.Action.MACHINE_ON,EAST,0);
                    h.runAfterDelay(15,()->{h.assertTrue(f.done(),"gate started filler");h.succeed();});
                });
            });
        });
    }
}
