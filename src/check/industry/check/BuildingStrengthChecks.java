package industry.check;

import industry.ic2.*;
import industry.buildcraft.*;
import static industry.ic2.Stacks.*;
import static industry.check.FactoryChecks.*;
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

import static industry.check.StrengthChecks.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.Vec3;

final class BuildingStrengthChecks {
    static void gel(GameTestHelper h){
        var at=new BlockPos(4,2,4);var p=h.absolutePos(at);
        state(h,state("buildcraft:quarry"),p,5,6);
        state(h,state("buildcraft:tank"),p,5,6);
        state(h,state("buildcraft:mining_tube"),p,-1,6);
        state(h,state("buildcraft:water_spring"),p,-1,3600000);
        state(h,state("buildcraft:landmark"),p,.25F,6);
        for(var stage:Gel.Stage.values()){
            var gel=state("buildcraft:water_gel").setValue(Gel.STAGE,stage);
            float strength=stage.ordinal()<4?3:stage==Gel.Stage.GEL?.1f:.6f;
            state(h,gel,p,strength,6);
            h.setBlock(at,gel);
            double reference=(strength+1)*32*Station.MJ;
            long actual=Works.cost(h.getLevel(),p);
            h.assertTrue(Math.abs(actual-reference)<8,"mine cost "+stage+" "+actual+" vs "+reference);
        }
        h.succeed();
    }
    static void pipe(GameTestHelper h){
        var d=(Duct)bc(h,3,2,4,"stone_transport_pipe");
        var w=h.getLevel();var p=d.getBlockPos();var s=d.getBlockState();
        state(h,s,p,.25F,1.8F);
        var source=h.makeMockPlayer(GameType.SURVIVAL);
        for(var side:Direction.values()){
            var center=Vec3.atCenterOf(p.relative(side,3));
            source.snapTo(center);
            var explosion=new ServerExplosion(w,source,null,null,center,4,false,Explosion.BlockInteraction.DESTROY);
            float strength=s.getExplosionResistance(w,p,explosion);
            h.assertTrue(Math.abs(strength-1.8F)<1e-5,"blast from "+side+" "+strength);
        }
        var blast=new ServerExplosion(w,null,null,null,Vec3.atCenterOf(p.west()),3,false,Explosion.BlockInteraction.DESTROY);
        h.assertTrue(Math.abs(s.getExplosionResistance(w,p,blast)-1.8F)<1E-5,"no direct source");
        h.succeed();
    }
}
