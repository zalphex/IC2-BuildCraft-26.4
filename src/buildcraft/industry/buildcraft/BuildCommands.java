package industry.buildcraft;

import industry.ic2.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import static industry.buildcraft.BuildCraft.*;


import net.minecraft.SharedConstants;
import net.minecraft.server.commands.ReloadCommand;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import static net.minecraft.commands.Commands.literal;

/** Query the loaded artifacts locally. No obsolete Forge remote updater or external connection. */
final class BuildCommands {
    static String version(String id){
        return ModList.get().getModContainerById(id).map(m->m.getModInfo().getVersion().toString()).orElse("?");
    }
    static void register(){
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e)->{
            var cmd=literal("buildcraft");
            cmd.then(literal("version").executes(c->IndustrialCommands.say(c.getSource(),
                "BuildCraft "+version(MODID)+" (8.0.0) · IC2 "+version("ic2")+" · Minecraft "+SharedConstants.getCurrentVersion().name()+
                " · NeoForge "+version("neoforge"))));
            cmd.then(literal("changelog").executes(c->{
                c.getSource().sendSuccess(()->Component.translatableWithFallback("buildcraft.commands.changes",
                    "BuildCraft %s · v8 machines and pipes, oil biomes, IC2 fuel support, dimensions below Y 0 and automatic loading of work sites.",version(MODID)),false);
                return 1;
            }));
            cmd.then(literal("reload").requires(net.minecraft.commands.Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS)).executes(c->{
                var s=c.getSource();
                ReloadCommand.reloadPacks(s.getServer().getPackRepository().getSelectedIds(),s);
                s.sendSuccess(()->Component.translatable("commands.reload.success"),true);
                return 1;
            }));
            e.getDispatcher().register(cmd);
        });
    }
}
