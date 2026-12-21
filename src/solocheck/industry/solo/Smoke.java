package industry.solo;
import net.minecraft.gametest.framework.*;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHooks;
@Mod("factorychecks")
public class Smoke {
    public Smoke(net.neoforged.bus.api.IEventBus bus) {
        industry.check.IndustrialChecks.register(bus);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e)->{
            if (e.getServer() instanceof GameTestServer && !GameTestHooks.isGametestEnabled()) GameTestTicker.SINGLETON.tick();
        });
    }
}
