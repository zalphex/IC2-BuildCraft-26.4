package industry.ic2;


import java.util.*;
import java.util.function.BiConsumer;
import net.minecraft.commands.*;
import net.minecraft.network.chat.Component;
import static net.minecraft.commands.suggestions.SuggestionProviders.serverOnly;
import net.minecraft.world.item.*;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import static net.minecraft.commands.Commands.*;
import static net.minecraft.commands.arguments.StringArgument.*;
import static net.minecraft.commands.arguments.IntegerArgument.*;
import static net.minecraft.commands.arguments.BooleanArgument.*;

/** Server command surface of the Experimental build. Uses the modern permission set. */
public final class IndustrialCommands {
    private static final org.slf4j.Logger LOG=com.mojang.logging.LogUtils.getLogger();
    public static volatile BiConsumer<String,Integer> localSprites;
    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> options(
            Collection<String> names,com.mojang.brigadier.suggestion.SuggestionsBuilder builder){
        String prefix=builder.getRemainingLowerCase();
        for(String name:names)if(name.toLowerCase(Locale.ROOT).startsWith(prefix))builder.suggest(name);
        return builder.buildFuture();
    }
    static void register(){NeoForge.EVENT_BUS.addListener(IndustrialCommands::commands);}
    public static int say(CommandSourceStack s,String text){
        s.sendSuccess(()->Component.literal(text),false);return 1;
    }
    private static int fail(CommandSourceStack s,String key,String fallback){
        s.sendFailure(Component.translatableWithFallback("ic2.commands."+key,fallback));return 0;
    }
    private static void commands(RegisterCommandsEvent event){
        var root=literal("ic2").requires(hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS));
        root.then(literal("currentItem").executes(c->say(c.getSource(),IngredientNames.current(c.getSource().getPlayerOrException().getMainHandItem()))));
        root.then(literal("itemNameWithVariant").executes(c->{
            var s=c.getSource();var item=s.getPlayerOrException().getMainHandItem();
            if(item.isEmpty())return say(s,"∅");
            if(!Stacks.id(item).startsWith("ic2:"))return fail(s,"foreign","Hold an IndustrialCraft item.");
            return say(s,IngredientNames.legacy(item)+" → "+Stacks.id(item));
        }));
        var owner=argument("owner",word()).suggests(serverOnly((server,c,b)->options(List.of("ic2"),b)));
        var species=argument("name",word()).suggests(serverOnly((server,c,b)->options(CropCard.all().stream().map(card->card.name).toList(),b)));
        root.then(literal("giveCrop").then(owner.then(species.then(argument("growth",integer(1,31)).then(
            argument("gain",integer(1,31)).then(argument("resistance",integer(1,31)).executes(c->{
                var s=c.getSource();var player=s.getPlayerOrException();
                var card=CropCard.byName(getString(c,"name").toLowerCase(Locale.ROOT));
                if(!player.getMainHandItem().isEmpty())return fail(s,"empty","The selected slot must be empty.");
                if(card==null||!card.enabled()||!getString(c,"owner").equalsIgnoreCase("ic2"))return fail(s,"crop","Unknown crop.");
                var seed=new CropCard.Seed(card,1,getInteger(c,"growth"),getInteger(c,"gain"),getInteger(c,"resistance"),4);
                player.setItemInHand(InteractionHand.MAIN_HAND,seed.bag());return say(s,"IC2 · "+card.name+" · "+seed.growth()+"/"+seed.gain()+"/"+seed.resistance());
            })))))));
        var debug=literal("debug");
        debug.then(literal("dumpUuValues").executes(c->{
            var s=c.getSource();var values=MatterIndex.get(s.getLevel()).amounts();
            values.forEach((key,value)->LOG.info("UU {} = {}",key,value));
            say(s,"UU · "+values.size()+" · logs/latest.log");return values.size();
        }));
        debug.then(literal("resolveIngredient").then(argument("name",greedyString())
            .suggests(serverOnly((server,c,b)->options(IngredientNames.names(),b)))
            .executes(c->{
                var s=c.getSource();var name=getString(c,"name");var result=IngredientNames.resolve(name);
                if(result.isEmpty())return fail(s,"missing","No matching ingredient.");
                say(s,name+" → "+result.size());
                for(int i=0;i<result.size();i++){
                    var row=result.get(i);
                    String text=Stacks.id(row)+" × "+row.getCount()+" · "+row.getHoverName().getString()+" · "+
                        String.join(", ",row.typeHolder().tags().map(t->"#"+t.location()).sorted().toList());
                    if(i<16)say(s,text);else LOG.info("{}",text);
                }
                return result.size();
            })));
        debug.then(literal("dumpTextures").then(argument("filter",greedyString()).executes(c->{
            var s=c.getSource();var run=localSprites;
            if(run==null||!s.getServer().isSingleplayer()||s.getPlayer()==null||
                !s.getServer().isSingleplayerOwner(s.getPlayer().nameAndId()))
                return fail(s,"client","Use the local client command /ic2c dumpTextures <name> <size>.");
            var query=getString(c,"filter");int split=query.lastIndexOf(' ');
            if(split<1)return fail(s,"texture","Expected an item pattern and a pixel size.");
            try{
                int size=Integer.parseInt(query.substring(split+1));
                if(size<1||size>4096)throw new NumberFormatException();
                run.accept(query.substring(0,split),size);return 1;
            }catch(NumberFormatException e){return fail(s,"pixels","Choose a size from 1 to 4096 pixels.");}
        })));
        debug.then(literal("dumpLargeGrids").executes(c->{
            var s=c.getSource();var all=GridReport.read(s.getServer());
            say(s,"IC2 · "+all.size()+" · EU");
            for(int i=0;i<Math.min(8,all.size());i++){
                var g=all.get(i);
                say(s,"#"+(i+1)+" · "+g.branches()+"/"+g.count()+" · "+g.level()+" ("+g.low().toShortString()+") – ("+g.high().toShortString()+")");
            }
            return all.size();
        }));
        var enet=literal("enet");
        for(var mode:List.of("logIssues","logUpdates")){
            enet.then(literal(mode).then(argument("value",bool()).executes(c->{
                boolean on=getBool(c,"value");
                if(mode.equals("logIssues"))EnergyGrid.logIssues=on;else EnergyGrid.logUpdates=on;
                return say(c.getSource(),"IC2 · "+mode+" = "+on);
            })));
        }
        root.then(debug.then(enet));
        var scan=literal("uu-world-scan");
        Map.of("tiny",128,"small",1024,"medium",2048,"large",4096).forEach((size,n)->scan.then(literal(size).executes(c->{
            var s=c.getSource();
            boolean started=DropSurvey.start(s.getLevel(),n,true,result->{
                if(result.cancelled())say(s,"UU · × "+result.areas()+"/"+n);
                else if(!result.error().isEmpty())s.sendFailure(Component.literal("UU · "+result.error()));
                else say(s,"UU · ✓ "+result.areas()+"/"+n+" · "+result.blocks()+" → "+result.materials());
            });
            if(!started)return fail(s,"busy","A world survey is already running.");
            return say(s,"UU · 0/"+n+" · /ic2 uu-world-scan status");
        })));
        scan.then(literal("status").executes(c->{
            var s=c.getSource();var r=DropSurvey.status(s.getLevel());
            return say(s,r==null?"UU · "+DropSurvey.values(s.getLevel()).size()+" · /ic2 uu-world-scan reset":
                "UU · "+r.areas()+"/"+r.total()+" · "+r.blocks()+" → "+r.materials());
        }));
        scan.then(literal("cancel").executes(c->DropSurvey.cancel(c.getSource().getLevel())?1:0));
        scan.then(literal("reset").executes(c->DropSurvey.reset(c.getSource().getLevel())?say(c.getSource(),"UU · ↺"):0));
        event.getDispatcher().register(root.then(scan));
    }
    private IndustrialCommands(){}
}
