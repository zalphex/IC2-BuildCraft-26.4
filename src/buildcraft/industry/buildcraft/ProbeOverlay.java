package industry.buildcraft;

import java.util.function.Function;
import mcjty.theoneprobe.api.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Loaded through The One Probe's getTheOneProbe IMC message. */
public final class ProbeOverlay implements Function<ITheOneProbe,Void>,IProbeInfoProvider {
    @Override public Void apply(ITheOneProbe api){
        api.registerProvider(this);
        return null;
    }
    @Override public Identifier getID(){return BuildCraft.key("production");}
    @Override public void addProbeInfo(ProbeMode mode,IProbeInfo info,Player player,Level level,BlockState state,IProbeHitData hit){
        if(!(state.getBlock() instanceof StationBlock)||!level.isLoaded(hit.getPos()))return;
        var machine=level.getBlockEntity(hit.getPos());
        if(!ProductionView.supported(machine))return;
        var view=ProductionView.of(machine);
        if(!view.result().isEmpty()){
            var menu=info.vertical();
            menu.horizontal(menu.defaultLayoutStyle().alignment(ElementAlignment.ALIGN_CENTER))
                .text(ProductionView.label("makes")).item(view.result());
            var row=menu.horizontal(menu.defaultLayoutStyle().alignment(ElementAlignment.ALIGN_CENTER))
                .text(ProductionView.label("using"));
            for(var stack:view.materials())row.item(stack);
        }
        if(view.energy()>0)info.text(view.laser());
    }
}
