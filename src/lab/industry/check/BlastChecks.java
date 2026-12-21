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
import net.minecraft.world.entity.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.*;
final class BlastChecks {
    static void arrows(GameTestHelper h){
        var fire=put(h,7,2,3,"itnt");
        var cold=put(h,7,2,7,"itnt");
        for(var block:List.of(fire,cold)){
            var a=new net.minecraft.world.entity.projectile.arrow.Arrow(EntityTypes.ARROW,h.getLevel());
            var target=Vec3.atCenterOf(block.getBlockPos());
            a.setPos(target.x-3,target.y,target.z);
            a.setNoGravity(true);a.setDeltaMovement(1,0,0);
            if(block==fire)a.igniteForSeconds(7);
            h.getLevel().addFreshEntity(a);
        }
        h.runAfterDelay(6,()->{
            var lit=h.getLevel().getEntitiesOfClass(Explosives.ChargeEntity.class,new AABB(fire.getBlockPos()).inflate(2));
            h.assertTrue(fire.isRemoved()&&!cold.isRemoved()&&lit.size()==1,"only the burning projectile ignites the charge");
            lit.forEach(Entity::discard);
            h.succeed();
        });
    }
    static void tnt(GameTestHelper h){
        var center=new BlockPos(5,2,5);
        for(var p:BlockPos.betweenClosed(center.offset(-2,-2,-2),center.offset(2,2,2))){
            if(p.distChessboard(center)==2)h.setBlock(p.immutable(),Blocks.OBSIDIAN);
        }
        h.setBlock(new BlockPos(5,1,5),Blocks.DIRT);h.setBlock(new BlockPos(6,2,5),Blocks.REDSTONE_BLOCK);
        var charge=(Explosives)put(h,5,2,5,"itnt");
        var box=new AABB(charge.getBlockPos()).inflate(2);
        h.runAfterDelay(5,()->{
            var lit=h.getLevel().getEntitiesOfClass(Explosives.ChargeEntity.class,box);
            h.assertTrue(lit.size()==1&&lit.getFirst().getType()==Explosives.PRIMED.get()&&lit.getFirst().getFuse()>50&&charge.isRemoved(),"moving primed entity");
        });
        h.runAfterDelay(68,()->{
            h.assertTrue(h.getLevel().getEntitiesOfClass(Explosives.ChargeEntity.class,box).isEmpty()
                &&h.getBlockState(new BlockPos(5,1,5)).isAir()&&h.getBlockState(new BlockPos(5,0,5)).is(Blocks.OBSIDIAN),"blast and shielding");h.succeed();
        });
    }
    static void defuse(GameTestHelper h){
        var m=(Explosives)put(h,4,1,4,"nuke");
        h.assertTrue(!m.light(h.getLevel(),false),"empty shell");
        m.setItem(INPUT,stack("itnt"));m.setItem(SECOND,stack("uranium_238"));
        h.assertTrue(m.strength()==5&&m.gameRadius()==1&&m.light(h.getLevel(),false),"game charge");
        var entity=h.getLevel().getEntitiesOfClass(Explosives.ChargeEntity.class,new AABB(m.getBlockPos()).inflate(1)).getFirst();
        var user=h.makeMockPlayer(GameType.SURVIVAL);
        user.setItemInHand(InteractionHand.MAIN_HAND,stack("wrench_new"));
        h.assertTrue(entity.getType()==Explosives.NUCLEAR.get()&&entity.getFuse()==300,"long fuse");
        entity.interact(user,InteractionHand.MAIN_HAND,Vec3.ZERO);
        h.assertTrue(entity.isRemoved()&&user.getMainHandItem().getDamageValue()==1,"defuse with wrench");h.succeed();
    }
    static void remote(GameTestHelper h){
        var remote=stack("remote");
        var p=new BlockPos(5,1,5);
        h.setBlock(p.below(),Blocks.STONE);
        var state=BuiltInRegistries.BLOCK.getOptional(Identifier.parse("ic2:dynamite")).orElseThrow().defaultBlockState();
        h.setBlock(p,state.setValue(Dynamite.Stick.LINKED,true));
        update(remote,t->t.store("ic2_targets",BlockPos.CODEC.listOf(),List.of(h.absolutePos(p))));
        Dynamite.launch(h.getLevel(),remote,null);
        h.assertTrue(h.getBlockState(p).isAir(),"remote removed charge");
        h.runAfterDelay(26,()->{
            h.assertTrue(h.getBlockState(p.below()).isAir(),"sticky charge hits support");h.succeed();
        });
    }
    static void radiation(GameTestHelper h){
        var user=h.makeMockPlayer(GameType.SURVIVAL);
        var powder=stack("uranium_235");
        powder.getItem().inventoryTick(powder,h.getLevel(),user,EquipmentSlot.MAINHAND);
        h.assertTrue(user.getEffect(Radiation.EFFECT).getDuration()==3000,"inventory exposure");
        var remedy=stack("terra_wart");
        remedy.getItem().finishUsingItem(remedy,h.getLevel(),user);
        h.assertTrue(user.getEffect(Radiation.EFFECT).getDuration()==2400,"wart removed 600 ticks");
        user.removeEffect(Radiation.EFFECT);
        for(var s:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET)){
            var name=switch(s){case HEAD->"hazmat_helmet";case CHEST->"hazmat_chestplate";case LEGS->"hazmat_leggings";default->"rubber_boots";};
            user.setItemSlot(s,stack(name));
        }
        powder.getItem().inventoryTick(powder,h.getLevel(),user,EquipmentSlot.MAINHAND);
        h.assertTrue(!user.hasEffect(Radiation.EFFECT),"hazmat protection");h.succeed();
    }
}
