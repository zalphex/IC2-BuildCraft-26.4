package industry.buildcraft;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import snownee.jade.api.*;
import snownee.jade.api.config.IPluginConfig;
import snownee.jade.api.ui.JadeUI;

/** The server and client providers share a UID. Only the Client class uses GUI types. */
@WailaPlugin
public final class JadeOverlay implements IWailaPlugin {
    private static final Identifier ID=BuildCraft.key("production");
    @Override public void register(IWailaCommonRegistration registration){
        registration.registerBlockDataProvider(Server.INSTANCE,StationBlock.class);
    }
    @Override public void registerClient(IWailaClientRegistration registration){
        registration.registerBlockComponent(Client.INSTANCE,StationBlock.class);
    }
    private enum Server implements IServerDataProvider<BlockAccessor> {
        INSTANCE;
        @Override public Identifier getUid(){return ID;}
        @Override public boolean shouldRequestData(BlockAccessor a){return ProductionView.supported(a.getBlockEntity());}
        @Override public void appendServerData(CompoundTag data,BlockAccessor a){
            var block=a.getBlockEntity();
            if(ProductionView.supported(block))ProductionView.of(block).write(data);
        }
    }
    private enum Client implements IBlockComponentProvider {
        INSTANCE;
        @Override public Identifier getUid(){return ID;}
        @Override public void appendTooltip(ITooltip tooltip,BlockAccessor a,IPluginConfig config){
            if(!ProductionView.supported(a.getBlockEntity()))return;
            var view=ProductionView.read(a.getServerData());
            if(!view.result().isEmpty()){
                tooltip.add(ProductionView.label("makes"));
                tooltip.append(JadeUI.item(view.result(),.8f));
                tooltip.add(ProductionView.label("using"));
                for(var material:view.materials())tooltip.append(JadeUI.item(material,.8f));
            }else if(view.bench())tooltip.add(ProductionView.label("none").copy().withStyle(net.minecraft.ChatFormatting.GRAY));
            if(view.energy()>0)tooltip.add(view.laser());
        }
    }
}
