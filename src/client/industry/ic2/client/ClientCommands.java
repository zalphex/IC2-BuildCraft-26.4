package industry.ic2.client;


import industry.ic2.*;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import static net.minecraft.commands.Commands.*;
import static net.minecraft.commands.arguments.StringArgument.*;
import static net.minecraft.commands.arguments.IntegerArgument.*;

final class ClientCommands {
    static void register(){
        NeoForge.EVENT_BUS.addListener(ClientCommands::commands);
        SpriteExport.register();
    }
    private static void commands(RegisterClientCommandsEvent event){
        var root=literal("ic2c");
        root.then(literal("currentItem").executes(c->{
            var p=Minecraft.getInstance().player;if(p==null)return 0;
            p.sendSystemMessage(Component.literal(IngredientNames.current(p.getMainHandItem())));return 1;
        }));
        var z=argument("z",integer()).executes(c->click(getInteger(c,"x"),getInteger(c,"y"),getInteger(c,"z"),Direction.UP));
        for(var d:Direction.values()){
            String name=d.getAxis().getName().toUpperCase(Locale.ROOT)+(d.getAxisDirection()==Direction.AxisDirection.POSITIVE?"P":"N");
            z.then(literal(name).executes(c->click(getInteger(c,"x"),getInteger(c,"y"),getInteger(c,"z"),d)));
        }
        root.then(literal("rightClick").then(argument("x",integer()).then(argument("y",integer()).then(z))));
        root.then(literal("dumpTextures").then(argument("query",greedyString()).executes(c->{
            var s=getString(c,"query");int split=s.lastIndexOf(' ');
            if(split<1)return 0;
            try{return SpriteExport.begin(s.substring(0,split),Integer.parseInt(s.substring(split+1)));}
            catch(NumberFormatException ex){return 0;}
        })));
        root.then(literal("cancel").executes(c->SpriteExport.stop()));
        event.getDispatcher().register(root);
    }
    private static int click(int x,int y,int z,Direction d){
        var mc=Minecraft.getInstance();var p=mc.player;var block=new BlockPos(x,y,z);
        if(p==null||mc.level==null||mc.gameMode==null||!p.isWithinBlockInteractionRange(block,0)
                ||!mc.level.isLoaded(block)||!mc.level.getWorldBorder().isWithinBounds(block))return 0;
        var point=Vec3.atCenterOf(block).relative(d,.5);
        var hit=new BlockHitResult(point,d,block,false);
        return mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,hit).consumesAction()?1:0;
    }
    private ClientCommands(){}
}
