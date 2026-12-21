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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.*;

final class LaserChecks {
    private static BlockPos at(int z){return new BlockPos(4,2,z);}
    private static Player user(GameTestHelper h){
        var p=h.makeMockPlayer(GameType.SURVIVAL);
        var pos=h.absolutePos(at(2));
        p.setPos(pos.getX()+.5,pos.getY()+.5-p.getEyeHeight(),pos.getZ()+.5);
        p.setYRot(0);p.setXRot(0);
        return p;
    }
    private static ItemStack fresh(Player p,int mode){
        var stack=stack("mining_laser");Laser.select(stack,mode);Charge.set(stack,20000);
        p.setItemInHand(InteractionHand.MAIN_HAND,stack);return stack;
    }
    private static void fire(GameTestHelper h,int mode,int cost,int count){
        var p=user(h);var stack=fresh(p,mode);
        if(mode==3||mode==7)h.assertTrue(Laser.fire(h.getLevel(),p,stack,null)==InteractionResult.PASS&&Charge.get(stack)==20000,"aim requires target");
        var result=Laser.fire(h.getLevel(),p,stack,h.absolutePos(at(3)));
        var beams=h.getLevel().getEntitiesOfClass(Laser.class,new AABB(h.absolutePos(at(2))).inflate(1.7));
        h.assertTrue(result==InteractionResult.SUCCESS&&Charge.get(stack)==20000-cost&&beams.size()==count,"mode "+mode+" charge "+Charge.get(stack)+" count "+beams.size());
    }
    private static void wall(GameTestHelper h){
        for(int x=0;x<=10;x++)for(int y=0;y<6;y++)h.setBlock(new BlockPos(x,y,7),Blocks.BEDROCK);
    }
    static void glass(GameTestHelper h){
        h.setBlock(at(3),Blocks.GLASS);h.setBlock(at(4),Blocks.STONE);h.setBlock(at(5),Blocks.BEDROCK);h.setBlock(at(6),Blocks.DIRT);
        fire(h,0,1250,1);
        h.runAfterDelay(12,()->{
            h.assertBlockPresent(Blocks.GLASS,at(3));h.assertBlockPresent(Blocks.AIR,at(4));
            h.assertBlockPresent(Blocks.BEDROCK,at(5));h.assertBlockPresent(Blocks.DIRT,at(6));h.succeed();
        });
    }
    static void low(GameTestHelper h){
        h.setBlock(at(3),Blocks.STONE);h.setBlock(at(4),Blocks.STONE);
        fire(h,1,100,1);
        h.runAfterDelay(12,()->{
            h.assertBlockPresent(Blocks.AIR,at(3));h.assertBlockPresent(Blocks.STONE,at(4));h.succeed();
        });
    }
    static void water(GameTestHelper h){
        h.setBlock(at(3),Blocks.WATER);h.setBlock(at(4),Blocks.STONE);
        fire(h,2,5000,1);
        h.runAfterDelay(12,()->{h.assertBlockPresent(Blocks.STONE,at(4));h.succeed();});
    }
    static void level(GameTestHelper h){
        var p=user(h);p.setXRot(80);
        var s=fresh(p,3);
        h.assertTrue(Laser.fire(h.getLevel(),p,s,h.absolutePos(at(3)))==InteractionResult.FAIL&&Charge.get(s)==20000,"vertical declined");
        h.setBlock(at(4),Blocks.STONE);h.setBlock(at(5),Blocks.BEDROCK);
        fire(h,3,3000,1);
        h.runAfterDelay(12,()->{h.assertBlockPresent(Blocks.AIR,at(4));h.succeed();});
    }
    static void smelt(GameTestHelper h){
        h.setBlock(at(3).below(),Blocks.STONE);h.setBlock(at(3),Blocks.SAND);h.setBlock(at(4),Blocks.DIRT);
        fire(h,4,2500,1);
        h.runAfterDelay(12,()->{h.assertBlockPresent(Blocks.GLASS,at(3));h.assertBlockPresent(Blocks.DIRT,at(4));h.succeed();});
    }
    static void scatter(GameTestHelper h){
        wall(h);fire(h,5,10000,25);
        h.runAfterDelay(12,()->{
            h.assertTrue(h.getLevel().getEntitiesOfClass(Laser.class,new AABB(h.absolutePos(at(5))).inflate(4)).isEmpty(),"beams stopped");h.succeed();
        });
    }
    static void wide(GameTestHelper h){
        wall(h);
        for(int x=-2;x<=2;x++)for(int y=-1;y<=1;y++)h.setBlock(at(4).offset(x,y,0),Blocks.STONE);
        fire(h,7,3000,9);
        h.runAfterDelay(12,()->{
            for(int x=-2;x<=2;x++)for(int y=-1;y<=1;y++)h.assertBlockPresent(Math.abs(x)==2?Blocks.STONE:Blocks.AIR,at(4).offset(x,y,0));
            h.succeed();
        });
    }
    static void blast(GameTestHelper h){
        var p=user(h);var s=fresh(p,6);Charge.set(s,4999);
        h.assertTrue(Laser.fire(h.getLevel(),p,s,null)==InteractionResult.FAIL&&Charge.get(s)==4999,"insufficient");
        for(int x=0;x<=10;x++)for(int y=0;y<6;y++)for(int z=0;z<=10;z++)
            if(y==0||y==5||x==0||x==10||z==0||z==10)h.setBlock(new BlockPos(x,y,z),Blocks.BEDROCK);
        h.setBlock(at(5),Blocks.DIRT);fire(h,6,5000,1);
        h.runAfterDelay(16,()->{h.assertBlockPresent(Blocks.AIR,at(5));h.succeed();});
    }
}
