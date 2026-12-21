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

import static net.minecraft.world.InteractionHand.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.effect.MobEffects;

final class OrchardChecks {
    static void irrigation(GameTestHelper h){
        var field=CropChecks.place(h,4,1,3);
        h.assertTrue(field.plant(new CropCard.Seed(CropCard.byName("reed"),3,0,0,31,4),false),"plant a mature crop");
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        for(var item:List.of(Items.WATER_BUCKET,Items.LAVA_BUCKET,Items.BUCKET)){
            p.setItemInHand(OFF_HAND,new ItemStack(item));
            h.assertTrue(field.interact(p,OFF_HAND)&&p.getOffhandItem().is(item)&&field.water()==0&&field.stage()==3,
                "indivisible bucket must not flush or harvest the plant");
        }
        p.setItemInHand(OFF_HAND,filled("minecraft:water",19));
        field.interact(p,OFF_HAND);
        h.assertTrue(field.water()==19&&volume(p.getOffhandItem())==0&&p.getOffhandItem().is(ic("fluid_cell")),"last sip leaves an empty cell");
        p.setItemInHand(OFF_HAND,filled("minecraft:water",980));
        field.interact(p,OFF_HAND);field.interact(p,OFF_HAND);
        h.assertTrue(field.water()==200&&volume(p.getOffhandItem())==799,"exact space and no overflow on second use");
        var builder=h.makeMockPlayer(GameType.CREATIVE);
        builder.setItemInHand(MAIN_HAND,filled("ic2:weed_ex",192));
        field.interact(builder,MAIN_HAND);
        h.assertTrue(field.weedEx()==100&&volume(builder.getMainHandItem())==192,"creative spray");
        h.assertTrue(field.treat(500,false)==50&&field.treat(500,true)==0&&field.weedEx()==150,"automation cap");
        h.succeed();
    }
    static void armor(GameTestHelper h){
        for(String name:List.of("advanced_batpack","alloy_chestplate","batpack","cf_pack","energy_pack","jetpack",
                "jetpack_electric","lappack","nightvision_goggles","solar_helmet","static_boots"))
            h.assertTrue(Protection.metal(stack(name)),name);
        for(String base:List.of("bronze","quantum","nano"))for(String slot:List.of("helmet","chestplate","leggings","boots"))
            h.assertTrue(Protection.metal(stack(base+"_"+slot)),base+" "+slot);
        for(String name:List.of("rubber_boots","hazmat_chestplate","hazmat_helmet","hazmat_leggings","minecraft:iron_helmet","minecraft:diamond_boots"))
            h.assertTrue(!Protection.metal(stack(name)),name);
        h.succeed();
    }
    static void unprotected(GameTestHelper h){attack(h,false);}
    static void protectedPlayer(GameTestHelper h){attack(h,true);}
    private static void attack(GameTestHelper h,boolean metal){
        var field=CropChecks.place(h,4,1,3);
        h.setBlock(3,0,3,Blocks.STONE);
        h.setBlock(4,0,4,Blocks.WATER);
        h.setBlock(4,1,4,Blocks.STONE);
        var pos=field.getBlockPos();
        var p=LabPlayers.survival(h);
        p.setItemSlot(EquipmentSlot.CHEST,stack(metal?"batpack":"minecraft:iron_chestplate"));
        p.snapTo(pos.getX()-.31,pos.getY(),pos.getZ()+.5,0,0);
        h.assertTrue(field.plant(new CropCard.Seed(CropCard.byName("eatingplant"),3,0,0,31,4),false),"plant");
        h.succeedWhen(()->{
            var reason=p.getLastDamageSource();
            h.assertTrue(reason!=null,"waiting for first crop tick");
            h.assertTrue(reason.getMsgId().equals("ic2.crop_eating")&&p.getHealth()<20,"damage "+reason+" "+p.getHealth());
            for(var effect:List.of(MobEffects.SLOWNESS,MobEffects.INVISIBILITY,MobEffects.BLINDNESS))
                h.assertTrue(p.hasEffect(effect)!=metal,"metal="+metal+" "+effect);
            if(!metal)h.assertTrue(p.getEffect(MobEffects.SLOWNESS).getAmplifier()==50,"predator slowness");
        });
    }
}
