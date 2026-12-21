package industry.ic2;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod("ic2")
public final class Industrial {
    public Industrial(IEventBus bus,net.neoforged.fml.ModContainer container) {
        IC2Profile.register(bus,container);
        Balance.register(container);
        bus.addListener(Equipment::fuels);
        ActiveChunks.register(bus,container);
        ChunkLoader.register(bus);
        AdvancedRecipe.register(bus);
        ProcessRecipe.register(bus);
        RecipeRules.register();
        Charge.register(bus);
        Radiation.register(bus);
        Explosives.register(bus);
        IndustrialDispenser.register(bus);
        IndustrialBoat.register(bus);
        FactorySounds.register(bus);
        OreSettings.register(bus,container);
        Terrain.register(bus);
        EnergyGrid.register();
        DropSurvey.register();
        IndustrialCommands.register();
        LiquidPipe.register();
        Controls.register(bus);
        Suit.register();
        PowerTools.register();
        FactoryMenu.register(bus);
        Handheld.register(bus);
        Seasonal.register();
        new Content("ic2", "mining_laser", bus, IndustrialMachine::create, null);
    }
}
