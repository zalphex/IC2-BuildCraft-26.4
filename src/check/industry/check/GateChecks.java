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
import static industry.buildcraft.LogicGate.*;
import static industry.check.FreightChecks.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.phys.*;

final class GateChecks {
    static LogicGate gate(GameTestHelper h,Duct d,Direction side,String name){
        h.assertTrue(d.fittings().attach(side,bs(name)),"attach "+name);return d.plug(side).gate;
    }
    static void click(GameTestHelper h){
        var a=pipe(h,3,3,"stone");var b=pipe(h,4,3,"stone");
        var user=h.makeMockPlayer(GameType.SURVIVAL);
        var p=a.getBlockPos();var center=Vec3.atCenterOf(p);
        var hit=new BlockHitResult(center.relative(EAST,.34),EAST,p,false);
        var plug=bs("pipe_plug",3);user.setItemInHand(InteractionHand.MAIN_HAND,plug);
        h.runAfterDelay(3,()->{
            h.assertTrue(a.connected(EAST)&&Mounts.interact(a,user,InteractionHand.MAIN_HAND,hit).consumesAction()&&plug.getCount()==2,"attach in world");
            h.runAfterDelay(3,()->{
                h.assertTrue(!a.connected(EAST)&&!b.connected(WEST),"block both arms");
                h.assertTrue(a.fittings().pick(hit).is(BuildCraft.item("pipe_plug")),"pick plug");
                h.assertTrue(a.fittings().remove(user,hit)&&a.plug(EAST)==null,"remove plug");
                h.assertTrue(a.fittings().attach(EAST,bs("red_lens")),"attach lens");
                h.runAfterDelay(3,()->{
                    var shape=a.getBlockState().getShape(h.getLevel(),p);
                    h.assertTrue(a.connected(EAST)&&b.connected(WEST)&&shape.bounds().maxX==1,"lens preserves connection");
                    var saved=(Duct)restore(h,a);
                    h.assertTrue(saved.plug(EAST).stack.is(BuildCraft.item("red_lens"))&&!saved.plug(EAST).solid(),"saved lens");h.succeed();
                });
            });
        });
    }
    static void lenses(GameTestHelper h){
        bin(h,1,3);var d=pipe(h,2,3,"stone");var sorter=pipe(h,3,3,"gold");
        var chosen=bin(h,4,3);var other=bin(h,3,4);
        h.assertTrue(d.fittings().attach(WEST,bs("blue_lens"))&&d.fittings().attach(EAST,bs("red_lens")),"place lenses");
        h.assertTrue(sorter.fittings().attach(EAST,bs("red_filter")),"place filter");
        h.runAfterDelay(3,()->{
            var input=new ItemStack(Items.REDSTONE,2);d.inject(input,WEST,13,.1,false);
            h.assertTrue(d.loads().getFirst().dye()==11,"entry recoloring");
            h.assertTrue(sorter.inject(input,EAST,4,.1,false)==0,"wrong color entry");
            sorter.inject(new ItemStack(Items.COAL,8),WEST,4,.1,false);
            sorter.inject(new ItemStack(Items.GOLD_INGOT,6),WEST,-1,.1,false);
            h.runAfterDelay(43,()->{
                h.assertTrue(chosen.countItem(Items.REDSTONE)==2&&other.countItem(Items.COAL)==8&&other.countItem(Items.GOLD_INGOT)==6,"output priority");
                h.succeed();
            });
        });
    }
    static void pulses(GameTestHelper h){
        var input=bin(h,2,3);input.setItem(0,new ItemStack(Items.COAL,4));
        var d=pipe(h,3,3,"wooden");var out=bin(h,4,3);
        d.fittings().attach(UP,bs("pulsar"));d.fittings().attach(NORTH,bs("power_adapter"));
        h.assertTrue(d.receiver(UP)==null&&d.receiver(NORTH)!=null&&d.plug(UP).solid(),"power port");
        h.runAfterDelay(3,()->{
            d.select(WEST);d.plug(UP).toggle();
            h.runAfterDelay(18,()->h.assertTrue(d.amount()==0&&input.countItem(Items.COAL)==4,"early pulse"));
            h.runAfterDelay(23,()->{
                h.assertTrue(d.amount()==1&&input.countItem(Items.COAL)==3,"pulse");d.plug(UP).toggle();
                h.runAfterDelay(30,()->{
                    h.assertTrue(out.countItem(Items.COAL)==1&&d.amount()==0,"pulsar stop");
                    var g=gate(h,d,DOWN,"basic_gate");
                    g.row(0).when(Test.TRUE,UP,0).then(Action.PULSE,UP,0);
                    h.runAfterDelay(48,()->{
                        h.assertTrue(g.active()&&d.plug(UP).automatic()&&out.countItem(Items.COAL)==2&&d.amount()==1,"gate driven pulse");h.succeed();
                    });
                });
            });
        });
    }
    static void pending(GameTestHelper h){
        var in=bin(h,2,3);var d=pipe(h,3,3,"wooden");var out=bin(h,4,3);
        d.fittings().attach(UP,bs("pulsar"));d.plug(UP).pulse(true);
        h.runAfterDelay(28,()->{
            d.select(WEST);in.setItem(0,new ItemStack(Items.COAL,5));
            h.runAfterDelay(60,()->{
                h.assertTrue(!d.plug(UP).running()&&in.countItem(Items.COAL)==4&&out.countItem(Items.COAL)==1,"retry exactly once");h.succeed();
            });
        });
    }
    static void logic(GameTestHelper h){
        var d=pipe(h,3,3,"stone");
        var src=bin(h,4,3);src.setItem(0,new ItemStack(Items.IRON_INGOT));
        var a=gate(h,d,NORTH,"gold_and_diamond_gate");
        var b=gate(h,d,SOUTH,"gold_or_diamond_gate");
        h.assertTrue(a.variant.slots()==4&&a.variant.tests()==3&&a.variant.actions()==3,"diamond parameters");
        for(var g:List.of(a,b)){
            g.row(0).when(Test.INVENTORY_CONTAINS,EAST,0).then(Action.REDSTONE,UP,0);
            g.row(0).sample=new ItemStack(Items.IRON_INGOT);g.row(0).outputSide=true;
            g.row(1).when(Test.INVENTORY_FULL,EAST,0);
            g.connect(0,true);
        }
        h.runAfterDelay(4,()->{
            h.assertTrue(!a.active()&&b.active()&&a.triggered(0)&&!a.triggered(1)&&d.outputSignal(SOUTH)==15&&d.outputSignal(NORTH)==0&&d.outputSignal(WEST)==0,"AND OR sided");
            var copy=((Duct)restore(h,d)).plug(SOUTH).gate;
            h.assertTrue(copy.joins()==1&&copy.row(0).sample.is(Items.IRON_INGOT)&&copy.row(1).test==Test.INVENTORY_FULL,"restore gate");
            var tool=bs("gate_copier");h.assertTrue(a.copy(tool,null)&&tool.has(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA),"copy");
            b.row(0).test=Test.NONE;b.connect(0,false);
            h.assertTrue(b.copy(tool,null)&&b.row(0).test==Test.INVENTORY_CONTAINS&&b.joins()==1&&!b.variant.and(),"paste preserves OR");
            src.setItem(0,new ItemStack(Items.COAL));
            h.runAfterDelay(3,()->{h.assertTrue(!b.active()&&d.outputSignal(SOUTH)==0,"off");h.succeed();});
        });
    }

    static void wire(GameTestHelper h){
        var d=pipe(h,2,4,"stone");var middle=(Duct)bc(h,3,2,4,"structure_pipe");var e=pipe(h,4,4,"stone");
        var a=gate(h,d,UP,"basic_gate");var b=gate(h,e,UP,"basic_gate");
        a.row(0).when(Test.TRUE,NORTH,0).then(Action.SIGNAL,UP,14);
        b.row(0).when(Test.WIRE_ON,EAST,14).then(Action.REDSTONE,UP,0);
        h.assertTrue(d.fittings().addWire(0,14)&&middle.fittings().addWire(4,14)&&middle.fittings().addWire(0,14)&&e.fittings().addWire(4,14),"wire");
        middle.fittings().addWire(7,14);middle.fittings().addWire(3,14);
        h.runAfterDelay(5,()->{
            h.assertTrue(a.active()&&b.active()&&middle.fittings().on(0)&&!middle.fittings().on(3)&&e.outputSignal(DOWN)==15,"isolated crossing or emission");
            h.assertTrue(!d.connected(EAST)&&middle.fittings().segments().size()==8,"structure supports wire only "+middle.fittings().segments().size());
            var drops=new ArrayList<ItemStack>();middle.addDrops(drops);
            h.assertTrue(drops.size()==4&&drops.stream().allMatch(s->s.is(BuildCraft.item("red_wire"))),"wire drops");
            middle.fittings().removeWire(0);
            h.runAfterDelay(4,()->{
                h.assertTrue(!b.active()&&!e.fittings().on(4)&&middle.fittings().on(4),"split");
                middle.fittings().addWire(0,14);
                h.runAfterDelay(4,()->{
                    h.assertTrue(b.active(),"reconnection");
                    h.setBlock(2,2,4,Blocks.AIR);
                    h.runAfterDelay(4,()->{h.assertTrue(!b.active()&&e.outputSignal(WEST)==0,"source removed");h.succeed();});
                });
            });
        });
    }
    static void colors(GameTestHelper h){
        var duct=pipe(h,3,4,"stone");var fit=duct.fittings();
        int red=DyeColor.RED.getId(),cyan=DyeColor.CYAN.getId();
        h.assertTrue(fit.addWire(0,red)&&fit.addWire(1,cyan),"two wire colours");
        var gate=gate(h,duct,UP,"basic_gate");
        gate.row(0).when(Test.TRUE,NORTH,0).then(Action.SIGNAL,UP,red);
        h.runAfterDelay(5,()->{
            h.assertTrue(fit.on(0)&&!fit.on(1),"red");
            var copy=(Duct)restore(h,duct);
            h.assertTrue(copy.mounted().wire(0)==red&&copy.mounted().wire(1)==cyan,"saved wire colours");
            gate.row(0).then(Action.SIGNAL,UP,cyan);
            h.runAfterDelay(5,()->{
                h.assertTrue(!fit.on(0)&&fit.on(1),"cyan");
                gate.row(0).test=Test.NONE;
                h.runAfterDelay(5,()->{
                    h.assertTrue(!fit.on(0)&&!fit.on(1),"signal reset");
                    var loot=new ArrayList<ItemStack>();duct.addDrops(loot);
                    for(String id:List.of("red_wire","cyan_wire","basic_gate"))
                        h.assertTrue(loot.stream().filter(s->s.is(BuildCraft.item(id))).count()==1,"drop "+id);
                    h.succeed();
                });
            });
        });
    }
    static void senses(GameTestHelper h){
        var d=(PowerDuct)bc(h,3,2,4,"iron_power_pipe");var tank=(Tank)bc(h,4,2,4,"tank");
        tank.tank(0).fill("buildcraft:oil",5000,true);
        var g=gate(h,d,UP,"gold_and_lapis_gate");
        h.assertTrue(g.variant.slots()==8,"gold slots");
        g.row(0).when(Test.FLUID_CONTAINS,EAST,0).then(Action.POWER_LIMIT,DOWN,5);
        g.row(0).sample=bs("oil_bucket");
        g.row(1).when(Test.FLUID_25,EAST,0);
        g.row(2).when(Test.FLUID_50,EAST,0);
        g.row(3).when(Test.FLUID_SPACE,EAST,0);g.row(3).sample=bs("oil_bucket");
        var engine=EngineChecks.engine(h,3,3,"stirling");
        g.row(4).when(Test.ENGINE_STAGE,NORTH,0);
        d.fittings().attach(SOUTH,bs("timer"));
        g.row(5).when(Test.TIMER_5,SOUTH,0);
        g.row(6).when(Test.TIMER_10,SOUTH,0);
        g.row(7).when(Test.TIMER_15,SOUTH,0);
        h.runAfterDelay(4,()->{
            h.assertTrue(d.shift()==5&&g.triggered(0)&&!g.triggered(1)&&g.triggered(2)&&g.triggered(3)&&g.triggered(4),"fluid and engine");
            h.succeed();
        });
    }
    static void labeled(GameTestHelper h){
        var user=h.makeMockPlayer(GameType.SURVIVAL);
        var hand=InteractionHand.OFF_HAND;
        var list=bs("list");user.setItemInHand(hand,list);
        var m=new GateMenu(63,user.getInventory(),"list",hand,NORTH,null,List.of());
        user.containerMenu=m;
        var model=net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA;
        h.assertTrue(new GateMenu.Rename(63,"Руды №2").apply(user)&&StockList.label(list).equals("Руды №2")&&!list.has(model),"offhand list name");
        h.assertTrue(!new GateMenu.Rename(64,"wrong").apply(user)&&!new GateMenu.Rename(63,"x".repeat(33)).apply(user),"window and length");
        m.setCarried(new ItemStack(Items.COPPER_INGOT));m.clicked(0,0,ContainerInput.PICKUP,user);
        h.assertTrue(m.clickMenuButton(user,2)&&StockList.label(list).equals("Руды №2")&&list.has(model),"used texture");
        var plate=stack("copper_plate");
        h.assertTrue(m.accepts(plate)&&StockList.matches(list,plate)&&!m.accepts(stack("tin_plate"))&&
            !m.accepts(new ItemStack(Items.IRON_ORE))&&m.accepts(new ItemStack(Items.RAW_COPPER)),"copper material");
        m.setCarried(ItemStack.EMPTY);m.clicked(0,0,ContainerInput.PICKUP,user);
        h.assertTrue(!list.has(model)&&StockList.label(list).equals("Руды №2"),"restored clean texture");
        user.setItemInHand(hand,ItemStack.EMPTY);
        h.assertTrue(!new GateMenu.Rename(63,"changed").apply(user)&&StockList.label(list).equals("Руды №2"),"ownership");
        user.containerMenu=user.inventoryMenu;h.succeed();
    }
    static void variants(GameTestHelper h){
        var colored=Brush.color(bs("stone_transport_pipe"),14);
        var plain=bs("stone_transport_pipe");
        h.assertTrue(Upgrade.meta(colored)==15&&Upgrade.meta(plain)==0&&Upgrade.meta(bs("red_wire"))==14&&Upgrade.meta(bs("red_paintbrush"))==15,"BC color mapping");
        h.assertTrue(VariantChecks.accepts(colored,plain,0,0)&&!VariantChecks.accepts(colored,plain,1,0)
            &&!VariantChecks.accepts(colored,bs("gold_transport_pipe"),0,0),"colored pipe filtering");
        h.assertTrue(VariantChecks.accepts(bs("iron_and_gate"),bs("basic_gate"),1,0)&&!VariantChecks.accepts(bs("iron_and_gate"),bs("basic_gate"),0,2)
            &&VariantChecks.accepts(bs("blueprint"),bs("template"),0,0)&&!VariantChecks.accepts(bs("blueprint"),bs("template"),1,0),"gate and snapshot");
        h.assertTrue(!StockList.matches(colored,plain)&&StockList.matches(bs("basic_gate"),bs("iron_and_gate"))
            &&StockList.category(bs("red_paintbrush"),bs("blue_paintbrush"),2)&&!StockList.matches(stack("bare_copper_cable"),stack("copper_cable")),"legacy list checks");
        h.succeed();
    }
    static void categories(GameTestHelper h){
        var base=new ItemStack(Items.IRON_PICKAXE);
        h.assertTrue(StockList.category(base,stack("bronze_pickaxe"),2)&&StockList.category(base,stack("drill"),2)
            &&!StockList.category(base,stack("drill"),3)&&!StockList.category(stack("drill"),base,2),"tool family versus exact class");
        h.assertTrue(StockList.category(stack("drill"),stack("diamond_drill"),3)&&StockList.category(new ItemStack(Items.SHEARS),stack("chainsaw"),2)
            &&StockList.category(new ItemStack(Items.IRON_SWORD),stack("nano_saber"),2),"powered tools");
        h.assertTrue(StockList.category(new ItemStack(Items.COPPER_ORE),new ItemStack(Items.DEEPSLATE_COPPER_ORE),6)
            &&!StockList.category(new ItemStack(Items.COPPER_ORE),new ItemStack(Items.IRON_ORE),6),"host rock independent");
        var oil=Stacks.filled("buildcraft:oil",475);
        var water=Stacks.filled("minecraft:water",391);
        try(var tx=net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()){
            h.assertTrue(StockList.category(oil,bs("oil_bucket"),4)&&!StockList.category(oil,water,4)&&StockList.category(oil,water,2)
                &&!StockList.category(oil,bs("oil_bucket"),2)&&StockList.category(stack("water_cell"),stack("lava_cell"),2),"vessel class");
            h.assertTrue(Stacks.volume(oil)==475&&Stacks.volume(water)==391,"filters do not empty samples");
        }
        h.succeed();
    }
    static void configure(GameTestHelper h){
        var d=pipe(h,3,3,"emzuli");
        var user=h.makeMockPlayer(GameType.SURVIVAL);user.snapTo(Vec3.atCenterOf(d.getBlockPos().east()));
        var g=gate(h,d,UP,"gold_or_diamond_gate");
        var menu=new GateMenu(1,user.getInventory(),g.itemId,InteractionHand.MAIN_HAND,UP,g,GateMenu.available(g));
        int choice=menu.choices.indexOf(GateMenu.Pick.test(Test.ITEMS_TRAVERSING,DOWN,0));
        int action=menu.choices.indexOf(GateMenu.Pick.doIt(Action.PRESET,DOWN,3));
        h.assertTrue(choice>=0&&action>=0&&menu.clickMenuButton(user,menu.select(0,choice))&&menu.clickMenuButton(user,menu.select(0,action)),"selector");
        menu.setCarried(new ItemStack(Items.CARROT,17));menu.clicked(0,0,ContainerInput.PICKUP,user);
        h.assertTrue(g.row(0).sample.getCount()==1&&menu.getCarried().getCount()==17&&g.row(0).actionValue==3,"ghost filter");
        h.assertTrue(!menu.clickMenuButton(user,menu.select(0,10000)),"bad selector");
        d.fittings().detach(UP);h.assertTrue(!menu.stillValid(user),"removed gate");
        var list=bs("list");user.setItemInHand(InteractionHand.MAIN_HAND,list);
        var page=new GateMenu(2,user.getInventory(),"list",InteractionHand.MAIN_HAND,NORTH,null,List.of());
        page.setCarried(stack("tin_ingot",8));page.clicked(0,0,ContainerInput.PICKUP,user);
        page.clicked(3,0,ContainerInput.PICKUP,user);
        h.assertTrue(StockList.matches(list,stack("tin_ingot"))&&!StockList.matches(list,stack("tin_dust")),"normal list");
        h.assertTrue(page.clickMenuButton(user,2)&&StockList.matches(list,stack("tin_dust"))&&page.slots.get(3).getItem().isEmpty(),"by material");
        h.succeed();
    }
}
