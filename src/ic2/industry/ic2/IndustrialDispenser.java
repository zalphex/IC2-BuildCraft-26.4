package industry.ic2;


import com.mojang.serialization.MapCodec;
import net.minecraft.core.dispenser.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.DispenserBlock;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

final class IndustrialDispenser implements DispenseBehavior {
    private static final MapCodec<IndustrialDispenser> CODEC=MapCodec.unit(new IndustrialDispenser());
    private static final Identifier NAME=Identifier.parse("ic2:industrial");
    static void register(IEventBus bus){
        var types=DeferredRegister.create(Registries.DISPENSE_BEHAVIOR_TYPE,"ic2");
        types.register(NAME.getPath(),()->CODEC);
        types.register(bus);
    }
    static void attach(Item.Properties p){p.dispensed(ResourceKey.create(Registries.DISPENSE_BEHAVIOR,NAME));}
    @Override public MapCodec<? extends DispenseBehavior> codec(){return CODEC;}
    @Override public DispenseResult execute(BlockSource source,ItemStack item){
        var world=source.level();
        var face=source.state().getValue(DispenserBlock.FACING);
        if(item.is(Stacks.ic("scrap_box"))){
            var drop=Equipment.Scrap.draw(world);
            DropItemDispenseBehavior.spawnItem(world,drop,6,face,DispenserBlock.getDispensePosition(source));
        }else if(item.is(Stacks.ic("itnt"))){
            var p=source.pos().relative(face);
            if(!world.isInWorldBounds(p)||!world.getWorldBorder().isWithinBounds(p)||!world.isLoaded(p)
                ||!world.getBlockState(p).canBeReplaced()||!Explosives.prime(world,p,Terrain.block("itnt"),5.5F,0,false,60))
                return DispenseResult.stoppingFailure();
        }else return DispenseResult.failure();
        item.shrink(1);
        return DispenseResult.success(item);
    }
}
