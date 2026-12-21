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
import static industry.buildcraft.Station.MJ;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.decoration.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Rotation;

final class WorkshopChecks {
    static void single(GameTestHelper h){
        var w=h.getLevel();var user=h.makeMockPlayer(GameType.SURVIVAL);
        var source=p(h,2,1,2);var dest=source.east(3);
        w.setBlockAndUpdate(source,Blocks.BRICKS.defaultBlockState());
        w.setBlockAndUpdate(dest.below(),Blocks.STONE.defaultBlockState());
        var blank=bs("single_schematic",3);
        user.setItemInHand(InteractionHand.MAIN_HAND,blank);user.snapTo(Vec3.atCenterOf(source.south(2)));
        var hit=new BlockHitResult(Vec3.atCenterOf(source),UP,source,false);
        var result=blank.getItem().onItemUseFirst(blank,new UseOnContext(user,InteractionHand.MAIN_HAND,hit));
        h.assertTrue(result.consumesAction()&&blank.getCount()==2,"split");
        int found=-1;var inv=user.getInventory();
        for(int i=0;i<inv.getContainerSize();i++)if(Card.schematic(inv.getItem(i)))found=i;
        h.assertTrue(found>=0,"card missing");
        var card=inv.removeItem(found,1);user.setItemInHand(InteractionHand.MAIN_HAND,card);
        h.assertTrue(card.getMaxStackSize()==1&&Card.stamp(card,w.registryAccess()).state().is(Blocks.BRICKS),"single");
        var ctx=new UseOnContext(user,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atBottomCenterOf(dest),UP,dest.below(),false));
        var item=card.getItem();
        h.assertTrue(!item.onItemUseFirst(card,ctx).consumesAction()&&w.isEmptyBlock(dest),"no material");
        inv.setItem(12,new ItemStack(Items.BRICKS,2));
        h.assertTrue(item.onItemUseFirst(card,ctx).consumesAction()&&w.getBlockState(dest).is(Blocks.BRICKS)&&inv.getItem(12).getCount()==1,"use single");
        user.setShiftKeyDown(true);item.use(w,user,InteractionHand.MAIN_HAND);
        h.assertTrue(!Card.schematic(card)&&card.getMaxStackSize()==16,"reset");h.succeed();
    }
    static void replace(GameTestHelper h){
        var w=h.getLevel();var a=p(h,3,1,3);var b=a.east();
        w.setBlockAndUpdate(a,Blocks.STONE.defaultBlockState());w.setBlockAndUpdate(b,Blocks.BRICKS.defaultBlockState());
        var card=card(h,take(h,new Area(a,b),false,NORTH));
        var r=(Replacer)bc(h,2,1,2,"replacer");
        r.setItem(0,card.copy());r.setItem(1,Card.one(Stamp.capture(w,a)));r.setItem(2,Card.one(Stamp.capture(w,b)));
        h.runAfterDelay(3,()->{
            var output=r.getItem(0);
            var old=Plans.load(Card.keyOf(card),w.registryAccess());var next=Plans.load(Card.keyOf(output),w.registryAccess());
            h.assertTrue(!Card.keyOf(output).equals(Card.keyOf(card))&&r.getItem(1).isEmpty()&&r.getItem(2).isEmpty(),"new content key");
            h.assertTrue(old.at(BlockPos.ZERO).state().is(Blocks.STONE)&&next.at(BlockPos.ZERO).state().is(Blocks.BRICKS)
                &&next.at(BlockPos.ZERO.east()).state().is(Blocks.BRICKS)&&Card.header(output).name().equals("Дом"),"independent versions");
            h.succeed();
        });
    }
    static void path(GameTestHelper h){
        var w=h.getLevel();var p1=SurveyChecks.mark(h,3,1,3,true);var p2=SurveyChecks.mark(h,7,1,3,true);
        var p3=SurveyChecks.mark(h,7,1,6,true);var survey=Survey.get(w);
        var a=p1.getBlockPos();var b=p2.getBlockPos();var c=p3.getBlockPos();
        h.assertTrue(survey.connect(a,b)&&survey.connect(b,c),"path");
        var source=p(h,8,1,8);w.setBlockAndUpdate(source,Blocks.BRICKS.defaultBlockState());
        var builder=(Builder)bc(h,2,1,3,"builder",WEST);builder.placed(null,ItemStack.EMPTY);
        h.assertTrue(builder.path().size()==3&&builder.steps()==8&&survey.chain(a)==null,"path consumed");
        var route=Builder.interpolate(List.of(BlockPos.ZERO,new BlockPos(4,4,4)));
        h.assertTrue(route.size()==5&&route.get(2).equals(new BlockPos(2,2,2)),"simultaneous diagonal steps");
        builder.setItem(0,card(h,take(h,new Area(source,source),false,WEST)));
        builder.accept(16000*MJ,false);builder.setItem(1,new ItemStack(Items.BRICKS,8));
        h.runAfterDelay(35,()->{
            h.assertTrue(builder.done()&&builder.current()==7&&builder.getItem(1).isEmpty(),"path completion "+builder.current());
            for(var p:Builder.interpolate(List.of(a,b,c)))h.assertTrue(w.getBlockState(p).is(Blocks.BRICKS),"path at "+p);
            h.succeed();
        });
    }
    static void fixtures(GameTestHelper h){
        var w=h.getLevel();var origin=p(h,2,1,2);var target=p(h,8,1,2);
        for(var p:List.of(origin,target))w.setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());
        var stand=new ArmorStand(EntityTypes.ARMOR_STAND,w);
        stand.snapTo(Vec3.atBottomCenterOf(origin),0,0);stand.setShowArms(true);stand.setNoBasePlate(true);
        stand.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
        stand.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.DIAMOND_SWORD));
        w.addFreshEntity(stand);
        var result=take(h,new Area(origin,origin.above()),false,WEST);
        h.assertTrue(result.fixtures().size()==1,"capture");
        var b=builder(h,card(h,result));
        b.setItem(1,new ItemStack(Items.IRON_HELMET));b.setItem(2,new ItemStack(Items.ARMOR_STAND));
        h.runAfterDelay(4,()->{
            h.assertTrue(!b.done()&&b.remaining().size()==3&&b.getItem(1).getCount()==1,"equipment check");
            b.setItem(3,new ItemStack(Items.DIAMOND_SWORD));
            h.runAfterDelay(5,()->{
                var entities=w.getEntitiesOfClass(ArmorStand.class,new Area(target,target.above()).bounds());
                h.assertTrue(entities.size()==1&&b.done()&&b.getItem(3).isEmpty(),"one copy "+entities.size()+" "+b.remaining());
                var e=entities.getFirst();
                h.assertTrue(!e.getUUID().equals(stand.getUUID())&&e.showArms()&&!e.showBasePlate()&&e.getMainHandItem().is(Items.DIAMOND_SWORD)&&
                    e.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET),"gear and uuid");
                h.succeed();
            });
        });
    }
}
