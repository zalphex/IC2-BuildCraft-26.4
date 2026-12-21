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
import net.minecraft.world.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import static industry.ic2.IndustrialBoat.Hull.*;

final class VehicleChecks {
    static void kit(GameTestHelper h){
        var level=h.getLevel();var p=h.makeMockPlayer(GameType.SURVIVAL);
        var kit=stack("mfsu_upgrade_kit",3);p.setItemInHand(InteractionHand.MAIN_HAND,kit);
        for(int i=0;i<2;i++){
            var old=put(h,3+i,1,3,i==0?"mfe":"chargepad_mfe",Direction.EAST);
            old.putEnergy(3960891);old.action(0,p);
            old.setItem(CHARGE,stack("drill"));old.setItem(DISCHARGE,stack("re_battery"));
            var pos=old.getBlockPos();
            h.assertTrue(ToolChecks.hit(p,pos,Direction.UP)==InteractionResult.SUCCESS,"upgrade");
            var newer=(IndustrialMachine)level.getBlockEntity(pos);
            h.assertTrue(newer.id.equals(i==0?"mfsu":"chargepad_mfsu")&&newer.tier()==4&&newer.energyCapacity()==40000000,"type");
            h.assertTrue(newer.energy()==3960891&&newer.mode()==1&&newer.facing()==Direction.EAST,"carry power and settings");
            expect(h,newer,CHARGE,"drill",1);expect(h,newer,DISCHARGE,"re_battery",1);
            h.assertTrue(level.getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(1.5)).isEmpty(),"no duplicate items");
            h.assertTrue(ToolChecks.hit(p,pos,Direction.UP)==InteractionResult.PASS,"no further upgrade");
        }
        h.assertTrue(kit.getCount()==1,"only two kits consumed");h.succeed();
    }
    static void boats(GameTestHelper h){
        var p=h.makeMockPlayer(GameType.SURVIVAL);var level=h.getLevel();
        var battery=stack("batpack");Charge.set(battery,9);
        p.setItemSlot(EquipmentSlot.CHEST,battery);
        h.assertTrue(IndustrialBoat.motor(p,false)&&Charge.get(battery)==9&&IndustrialBoat.motor(p,true)&&IndustrialBoat.motor(p,true)
                &&!IndustrialBoat.motor(p,true)&&Charge.get(battery)==1,"motor");
        var pos=h.absolutePos(new BlockPos(3,1,3));
        for(int x=1;x<10;x++)for(int z=1;z<10;z++){
            h.setBlock(new BlockPos(x,0,z),Blocks.OBSIDIAN);
            h.setBlock(new BlockPos(x,1,z),x==5||x==1||x==9||z==1||z==9?Blocks.OBSIDIAN:x<5?Blocks.WATER:Blocks.LAVA);
        }
        var a=new IndustrialBoat(ELECTRIC.type.get(),level,ELECTRIC);var b=new IndustrialBoat(CARBON.type.get(),level,CARBON);
        h.assertTrue(a.canBoatInFluid(Fluids.LAVA.builtInRegistryHolder())&&a.fireImmune()&&a.canBoatInFluid(Fluids.WATER.builtInRegistryHolder())
            &&!b.canBoatInFluid(Fluids.LAVA.builtInRegistryHolder())&&b.canBoatInFluid(Fluids.WATER.builtInRegistryHolder()),"liquids");
        h.assertTrue(a.getPickResult().is(ic("electric_boat"))&&b.getPickResult().is(ic("carbon_boat")),"pick result");
        a.setInitialPos(pos.getX()+4.5,pos.getY()+1.1,pos.getZ()+.5);b.setInitialPos(pos.getX()+.5,pos.getY()+1.1,pos.getZ()+.5);
        level.addFreshEntity(a);level.addFreshEntity(b);
        h.runAfterDelay(60,()->{
            h.assertTrue(!a.isRemoved()&&!b.isRemoved()&&a.getY()>pos.getY()+.25&&b.getY()>pos.getY()+.25,"buoyancy "+(a.getY()-pos.getY())+" "+(b.getY()-pos.getY()));
            h.succeed();
        });
    }
    static void landing(GameTestHelper h){
        var w=h.getLevel();var pos=h.absolutePos(new BlockPos(4,0,4));h.setBlock(new BlockPos(4,0,4),Blocks.STONE);
        var a=new IndustrialBoat(RUBBER.type.get(),w,RUBBER);
        a.setInitialPos(pos.getX()+.5,pos.getY()+5,pos.getZ()+.5);w.addFreshEntity(a);
        h.runAfterDelay(32,()->{
            var drops=w.getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(3));
            h.assertTrue(a.isRemoved()&&drops.size()==1&&drops.getFirst().getItem().is(ic("broken_rubber_boat")),"fall "+a.fallDistance+" "+drops);
            h.succeed();
        });
    }
}
