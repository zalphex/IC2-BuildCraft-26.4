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
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.decoration.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.GameType;

final class BlueprintChecks {
    static BlockPos p(GameTestHelper h,int x,int y,int z){return h.absolutePos(new BlockPos(x,y,z));}
    static Snapshot take(GameTestHelper h,Area a,boolean template,Direction d){
        var scan=new Snapshot.Scan(a,template,a.min(),d);
        while(!scan.finished())scan.next(h.getLevel());return scan.finish(h.getLevel());
    }
    static ItemStack card(GameTestHelper h,Snapshot result){
        var key=Plans.save(result,h.getLevel().registryAccess());
        h.assertTrue(Plans.valid(key),"save snapshot");
        return new Card.Header(key,result.template,null,"Тест",123456,"Дом").stack();
    }
    static Builder builder(GameTestHelper h,ItemStack s){
        var b=(Builder)bc(h,8,1,1,"builder",NORTH);b.placed(null,ItemStack.EMPTY);b.setItem(0,s);b.accept(16000*MJ,false);return b;
    }
    static void scan(GameTestHelper h){
        var w=h.getLevel();var box=new Area(p(h,1,1,1),p(h,9,5,9));
        var reg=w.registryAccess();
        for(int i=0;i<405;i++){
            var point=Snapshot.Scan.point(box,i);
            if(i%11==0)w.setBlockAndUpdate(point,Blocks.OBSIDIAN.defaultBlockState());
            if(i!=0)h.assertTrue(point.distManhattan(Snapshot.Scan.point(box,i-1))==1,"continuous XZY scan");
        }
        var scan=new Snapshot.Scan(box,false,box.min(),WEST);
        h.assertTrue(scan.next(w)==300&&!scan.finished(),"300 blueprint");
        var reloaded=Snapshot.Scan.restore(box,scan.save(reg),reg);
        h.assertTrue(reloaded.cursor()==300&&reloaded.next(w)==105&&reloaded.finished(),"resume");
        var blueprint=reloaded.finish(w);
        var used=card(h,blueprint);var header=Card.header(used);
        h.assertTrue(used.getMaxStackSize()==1&&bs("blueprint").getMaxStackSize()==16&&header.name().equals("Дом"),"stack limits");
        var copy=Plans.load(header.key(),reg);
        h.assertTrue(copy!=null&&copy.variants()==2&&copy.count()==405,"palette");
        var template=new Snapshot.Scan(box,true,box.min(),WEST);
        h.assertTrue(template.next(w)==405,"template throughput");var pattern=template.finish(w);
        for(int i=0;i<405;i++){
            var rel=Snapshot.Scan.point(box,i).subtract(box.min());
            h.assertTrue(copy.occupied(rel)==(i%11==0)&&pattern.occupied(rel)==(i%11==0),"index "+i);
        }
        var packed=copy.write(reg);var pages=packed.getListOrEmpty("Pages");
        pages.getCompoundOrEmpty(0).putInt("At",Integer.MAX_VALUE);
        boolean invalid=false;
        try{Snapshot.read(packed,reg);}catch(IllegalArgumentException ex){invalid=true;}
        h.assertTrue(invalid&&Plans.load("../not-a-key",reg)==null,"reject invalid offsets and keys");
        h.succeed();
    }
    static Architect architect(GameTestHelper h,boolean template){
        var marker=SurveyChecks.mark(h,2,1,2,false);SurveyChecks.mark(h,4,1,2,false);SurveyChecks.mark(h,2,1,4,false);
        Survey.get(h.getLevel()).manual(marker.getBlockPos());
        var table=(Architect)bc(h,1,1,2,"architect_table",WEST);
        table.placed(null,ItemStack.EMPTY);
        h.assertTrue(table.box()!=null&&table.box().volume()==9,"box");
        table.setItem(0,bs(template?"template":"blueprint",2));table.title("Склад № 1");return table;
    }
    static void rotated(GameTestHelper h){
        var table=architect(h,false);var w=h.getLevel();
        var c=p(h,3,1,2);
        w.setBlockAndUpdate(c,Blocks.CHEST.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,EAST));
        var chest=(ChestBlockEntity)w.getBlockEntity(c);chest.setItem(5,new ItemStack(Items.DIAMOND,3));chest.setItem(11,new ItemStack(Items.DIAMOND,2));
        w.setBlockAndUpdate(p(h,2,1,4),Blocks.STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE,SlabType.DOUBLE));
        h.runAfterDelay(3,()->{
            var output=table.removeItem(1,1);
            h.assertTrue(Card.header(output)!=null&&Card.header(output).name().equals("Склад № 1")&&table.getItem(0).getCount()==1,"output");
            var b=builder(h,output);b.setItem(1,new ItemStack(Items.CHEST));b.setItem(2,new ItemStack(Items.DIAMOND,4));
            b.setItem(3,new ItemStack(Items.STONE_SLAB,2));
            h.runAfterDelay(9,()->{
                h.assertTrue(b.getItem(1).getCount()==1&&b.getItem(2).getCount()==4,"no partial extraction");
                h.assertTrue(b.leftToPlace()==1&&b.remaining().stream().anyMatch(s->s.is(Items.DIAMOND)&&s.getCount()==5),"5 diamond bill "+b.remaining());
                h.assertTrue(w.getBlockState(p(h,6,1,2)).is(Blocks.STONE_SLAB)&&w.getBlockState(p(h,6,1,2)).getValue(BlockStateProperties.SLAB_TYPE)==SlabType.DOUBLE,"slab");
                b.setItem(2,new ItemStack(Items.DIAMOND,6));
                h.runAfterDelay(9,()->{
                    var st=w.getBlockState(p(h,8,1,3));
                    h.assertTrue(st.is(Blocks.CHEST)&&st.getValue(BlockStateProperties.HORIZONTAL_FACING)==SOUTH,"rotated chest "+st+" / "+b.site());
                    var made=(ChestBlockEntity)w.getBlockEntity(p(h,8,1,3));
                    h.assertTrue(made.getItem(5).getCount()==3&&made.getItem(11).getCount()==2&&b.getItem(2).getCount()==1&&
                        b.remaining().isEmpty()&&b.done()&&chest.getItem(5).getCount()==3,"contents and accounting");
                    h.succeed();
                });
            });
        });
    }
    static void template(GameTestHelper h){
        var table=architect(h,true);var w=h.getLevel();
        w.setBlockAndUpdate(p(h,2,1,2),Blocks.DIAMOND_BLOCK.defaultBlockState());
        w.setBlockAndUpdate(p(h,4,1,3),Blocks.BRICKS.defaultBlockState());
        h.runAfterDelay(4,()->{
            var s=table.removeItem(1,1);var b=builder(h,s);
            b.setItem(1,new ItemStack(Items.GLASS,3));
            h.runAfterDelay(10,()->{
                h.assertTrue(b.done()&&b.getItem(1).getCount()==1&&w.getBlockState(p(h,8,1,2)).is(Blocks.GLASS)
                    &&w.getBlockState(p(h,7,1,4)).is(Blocks.GLASS)&&b.remaining().isEmpty(),"mask uses selected material");
                h.succeed();
            });
        });
    }
    static void fluids(GameTestHelper h){
        var w=h.getLevel();var cell=p(h,3,1,3);var target=p(h,8,1,2);
        for(var p:List.of(cell,target))for(var side:List.of(WEST,EAST,SOUTH,NORTH,DOWN))
            w.setBlockAndUpdate(p.relative(side),Blocks.STONE.defaultBlockState());
        w.setBlockAndUpdate(cell,Blocks.WATER.defaultBlockState());
        var b=builder(h,card(h,take(h,new Area(cell,cell),false,NORTH)));
        b.tank(0).fill("minecraft:water",600,true);b.tank(1).fill("minecraft:water",399,true);
        h.runAfterDelay(4,()->{
            h.assertTrue(w.isEmptyBlock(target)&&b.tank(0).amount()==600&&b.remaining().getFirst().is(Items.WATER_BUCKET),"no partial liquid");
            b.tank(1).fill("minecraft:water",1,true);
            h.runAfterDelay(7,()->{
                h.assertTrue(b.done()&&w.getFluidState(target).isSource()&&b.tank(0).amount()==0&&b.tank(1).amount()==0,"liquid from two tanks");
                h.succeed();
            });
        });
    }
    static void pipes(GameTestHelper h){
        var w=h.getLevel();var c=p(h,3,1,3);var target=p(h,8,1,2);
        var d=(ItemDuct)bc(h,3,1,3,"diamond_transport_pipe");
        w.setBlockAndUpdate(c.west(),Blocks.CHEST.defaultBlockState());
        d.paint(4);d.template(EAST.ordinal()*9,new ItemStack(Items.DIAMOND,7));
        h.assertTrue(d.fittings().attach(NORTH,bs("blue_lens"))&&d.fittings().addWire(0,14),"mount");
        var gate=GateChecks.gate(h,d,UP,"iron_and_gate");
        gate.row(0).when(LogicGate.Test.TRUE,WEST,0).then(LogicGate.Action.REDSTONE,NORTH,0);
        h.runAfterDelay(3,()->{
            h.assertTrue(d.inject(new ItemStack(Items.GOLD_INGOT,18),WEST,4,.02,false)==18,"live cargo");
            var s=card(h,take(h,new Area(c,c),false,WEST));
            var b=builder(h,s);b.setItem(1,bs("diamond_transport_pipe"));b.setItem(2,bs("blue_lens"));b.setItem(3,bs("iron_and_gate"));
            h.runAfterDelay(4,()->{
                h.assertTrue(b.getItem(1).getCount()==1&&b.remaining().size()==4,"incomplete stock must stay untouched "+b.remaining());
                b.setItem(4,bs("red_wire"));
                h.runAfterDelay(3,()->{
                    h.assertTrue(b.getItem(4).getCount()==1&&w.getBlockEntity(target)==null,"unpainted pipe must not pay for painted pipe");
                    b.setItem(1,d.product());
                });
                h.runAfterDelay(8,()->{
                    var built=(ItemDuct)w.getBlockEntity(target);
                    h.assertTrue(built!=null&&built.color()==4&&built.amount()==0&&built.ghost(9*SOUTH.ordinal()).getCount()==7,"pipe configuration without live freight");
                    h.assertTrue(built.plug(EAST)!=null&&built.plug(EAST).stack.is(BuildCraft.item("blue_lens"))&&built.plug(UP).gate.row(0).to==EAST&&built.mounted().wire(4)==14,"rotated fittings");
                    h.assertTrue(b.done()&&b.getItem(1).isEmpty()&&b.getItem(2).isEmpty()&&b.getItem(3).isEmpty()&&b.getItem(4).isEmpty(),"paid materials");h.succeed();
                });
            });
        });
    }
}
