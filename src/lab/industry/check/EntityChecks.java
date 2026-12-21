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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.*;
import net.minecraft.world.item.ProjectileItem;

final class EntityChecks {
    static void types(GameTestHelper h){
        var required=new TreeSet<>(List.of("mining_laser","dynamite","sticky_dynamite","itnt","nuke",
            "carbon_boat","rubber_boat","electric_boat","particle","fireproof_item"));
        var actual=new TreeSet<String>();
        for(var id:BuiltInRegistries.ENTITY_TYPE.keySet())if(id.getNamespace().equals("ic2"))actual.add(id.getPath());
        h.assertTrue(actual.equals(required),"entity registration "+actual);
        for(var name:List.of("dynamite","dynamite_sticky")){
            var charge=stack(name);
            var shot=((ProjectileItem)charge.getItem()).asProjectile(h.getLevel(),Vec3.atCenterOf(h.absolutePos(BlockPos.ZERO)),charge,Direction.UP);
            var key=BuiltInRegistries.ENTITY_TYPE.getKey(shot.getType());
            h.assertTrue(key.getPath().equals(name.equals("dynamite")?name:"sticky_dynamite"),"separate dynamite "+key);
        }
        h.assertTrue(BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse("ic2:explosive"))==Explosives.PRIMED.get()&&
            BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse("ic2:laser"))==Explosives.LASER.get(),"old ids still resolve");
        h.succeed();
    }
    static void lava(GameTestHelper h){
        var p=new BlockPos(4,2,4);var level=h.getLevel();var absolute=h.absolutePos(p);
        for(var face:Direction.values())if(face!=Direction.UP)h.setBlock(p.relative(face),Blocks.OBSIDIAN);
        h.setBlock(p,Blocks.LAVA);
        var boat=stack("electric_boat");
        var drop=new ItemEntity(level,absolute.getX()+.5,absolute.getY()+.1,absolute.getZ()+.5,boat,0,0,0);
        var owner=UUID.randomUUID();
        drop.setTarget(owner);drop.setDefaultPickUpDelay();
        level.addFreshEntity(drop);
        h.runAfterDelay(48,()->{
            var results=level.getEntitiesOfClass(ItemEntity.class,new AABB(absolute).inflate(2),e->e.getItem().is(ic("electric_boat")));
            h.assertTrue(results.size()==1,"electric boat in lava count "+results.size());
            var found=results.getFirst();
            h.assertTrue(found.getType()==IndustrialBoat.DROPPED.get()&&found.fireImmune()&&!found.isOnFire()&&found.getItem().getCount()==1&&
                owner.equals(found.getTarget()),"surviving boat retains owner");
            h.assertTrue(!stack("rubber_boat").getItem().hasCustomEntity(stack("rubber_boat"))&&
                !stack("carbon_boat").getItem().hasCustomEntity(stack("carbon_boat")),"only electric is fireproof");
            found.discard();h.succeed();
        });
    }
    static void passenger(GameTestHelper h){
        var level=h.getLevel();var cell=new BlockPos(4,2,4);
        for(int x=1;x<=7;x++)for(int z=1;z<=7;z++){
            h.setBlock(new BlockPos(x,1,z),Blocks.OBSIDIAN);
            h.setBlock(new BlockPos(x,2,z),x==1||z==1||x==7||z==7?Blocks.OBSIDIAN:Blocks.LAVA);
        }
        var anchor=Vec3.atBottomCenterOf(h.absolutePos(cell)).add(0,.6,0);
        var hull=IndustrialBoat.Hull.ELECTRIC;
        var vessel=new IndustrialBoat(hull.type.get(),level,hull);
        vessel.setInitialPos(anchor.x,anchor.y,anchor.z);level.addFreshEntity(vessel);
        var first=EntityTypes.PIG.create(level,EntitySpawnReason.COMMAND);
        var second=EntityTypes.PIG.create(level,EntitySpawnReason.COMMAND);
        for(var rider:List.of(first,second)){
            rider.setNoAi(true);rider.setPos(anchor.add(0,1,0));level.addFreshEntity(rider);
            h.assertTrue(rider.startRiding(vessel,true,true),"board electric hull");
        }
        h.runAfterDelay(37,()->{
            for(var rider:List.of(first,second)){
                h.assertTrue(rider.isAlive()&&rider.getHealth()==rider.getMaxHealth()&&rider.getVehicle()==vessel&&!rider.isOnFire(),"safe seat "+rider);
            }
            first.stopRiding();second.stopRiding();vessel.discard();
            first.setPos(anchor.add(0,-.5,0));first.applyEffectsFromBlocks(first.position(),first.position());
            h.assertTrue(first.getHealth()<first.getMaxHealth(),"no lava protection after leaving");
            first.discard();second.discard();h.succeed();
        });
    }
    static void particle(GameTestHelper h){
        var user=h.makeMockPlayer(GameType.SURVIVAL);
        var start=Vec3.atCenterOf(h.absolutePos(new BlockPos(1,3,5)));
        user.snapTo(start.x,start.y-user.getEyeHeight(),start.z,-90,0);
        var sand=new BlockPos(3,3,6);var water=new BlockPos(6,3,6);
        h.setBlock(sand,Blocks.SAND);h.setBlock(water,Blocks.WATER);
        var entity=HeatParticle.from(user);var from=entity.position();entity.tick();
        h.assertTrue(!entity.isRemoved()&&Math.abs(entity.position().distanceTo(from)-8)<.001,"particle travel");
        h.assertTrue(h.getBlockState(sand).is(Blocks.GLASS)&&h.getBlockState(water).isAir(),"smelt and evaporation "+h.getBlockState(sand)+" "+h.getBlockState(water));
        entity.discard();h.succeed();
    }
}
