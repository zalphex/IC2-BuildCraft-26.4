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

import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import io.netty.channel.embedded.EmbeddedChannel;

/** GameTestHelper.makeMockServerPlayerInLevel hardcodes the return of gameMode() to CREATIVE in 26.4. */
final class LabPlayers {
    static ServerPlayer connect(GameTestHelper h,GameType type){
        var p=(ServerPlayer)h.makeMockServerPlayer(type);
        var connection=new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection,p,CommonListenerCookie.createInitial(p.getGameProfile(),false));
        p.setGameMode(type);
        p.connection.markClientLoaded();
        p.setInvulnerableTime(0);
        h.assertTrue(p.gameMode()==type&&p.gameMode.getGameModeForPlayer()==type&&p.isCreative()==(type==GameType.CREATIVE),"mock player game mode");
        return p;
    }
    static ServerPlayer survival(GameTestHelper h){return connect(h,GameType.SURVIVAL);}
}
