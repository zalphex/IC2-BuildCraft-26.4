package industry.ic2.client;

import industry.ic2.*;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.gui.VanillaHudLayers;
import net.neoforged.neoforge.common.NeoForge;

final class Visor {
    private static final EquipmentSlot[] PARTS={EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
    private static Jets sound;
    static void register(IEventBus bus){
        bus.addListener((RegisterHudLayersEvent e)->e.registerAbove(VanillaHudLayers.HOTBAR,Identifier.parse("ic2:visor"),Visor::extract));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e)->{
            Minecraft mc=Minecraft.getInstance();
            if(mc.player==null||!Suit.flying(mc.player)){
                if(sound!=null)mc.getSoundManager().stop(sound);
                sound=null;
            }else if(sound==null||sound.isStopped()){
                sound=new Jets(mc.player);mc.getSoundManager().play(sound);
            }
        });
    }
    private static int percent(ItemStack s){
        if(Charge.capacity(s)>0)return (int)(100L*Charge.get(s)/Charge.capacity(s));
        if(s.getItem() instanceof ClassicFoam)return 100*ClassicFoam.contents(s)/ClassicFoam.capacity(s);
        if(s.getItem() instanceof FluidGear gear)return Math.clamp(100L*Stacks.volume(s)/gear.capacity,0,100);
        if(s.isDamageableItem())return (int)(100L*(s.getMaxDamage()-s.getDamageValue())/s.getMaxDamage());
        return -1;
    }
    /** IC2 item HUD information takes the place of the ordinary hover tooltip. */
    static List<Component> details(ItemStack stack,Player player,boolean advanced){
        String id=Stacks.id(stack);
        if(id.equals("ic2:single_use_battery"))return List.of(Component.literal("1200 EU"));
        if(stack.getItem() instanceof Upgrade)return List.of(Component.translatable("ic2.hud.upgrade"));
        if(id.equals("ic2:forge_hammer")||id.equals("ic2:cutter"))
            return List.of(Component.translatable("ic2.item.ItemTool.tooltip.UsesLeft",stack.getMaxDamage()-stack.getDamageValue()));
        if(FluidGear.container(stack)){
            int amount=Stacks.volume(stack);
            if(amount==0)return List.of(Component.translatable("ic2.item.FluidContainer.Empty"));
            String type=Stacks.fluid(stack);
            Component name=stack.getItem() instanceof FluidGear&&!id.equals("ic2:foam_sprayer")
                ?Component.translatable(Identifier.parse(type).toLanguageKey("fluid")):Component.literal(type);
            return List.of(Component.literal("< ").append(name).append(", "+amount+" mB >"));
        }
        var spec=Charge.spec(stack);
        if(spec!=null&&id.startsWith("ic2:")){
            var charge=Charge.status(stack,spec);
            if(id.equals("ic2:mining_laser"))return List.of(charge,Charge.powerTier(spec),Laser.label(stack));
            if(Charge.battery(stack)||switch(id){
                case "ic2:nightvision_goggles","ic2:electric_wrench","ic2:obscurator","ic2:scanner","ic2:advanced_scanner",
                     "ic2:cropnalyzer","ic2:debug_item"->true;
                default->false;
            })return List.of(charge);
            return List.of(charge,Charge.powerTier(spec));
        }
        var lines=stack.getTooltipLines(Item.TooltipContext.of(player.level()),player,advanced?TooltipFlag.ADVANCED:TooltipFlag.NORMAL);
        return lines.isEmpty()?List.of():lines.subList(1,lines.size());
    }
    private static void extract(GuiGraphicsExtractor graphics){
        var mc=Minecraft.getInstance();var p=mc.player;
        if(p==null||p.isSpectator())return;
        var helm=p.getItemBySlot(EquipmentSlot.HEAD);
        if(Charge.get(helm)<=0)return;
        int mode=Suit.hud(helm);
        if(mode==0)return;
        var ui=new Panels(graphics,0,0);
        ui.image(Panels.tex("guioverlay"),0,0,0,0,71,69);
        for(int i=0;i<4;i++){
            var stack=p.getItemBySlot(PARTS[i]);if(stack.isEmpty())continue;
            int charge=percent(stack);
            if(charge<0)continue;
            graphics.item(stack,5,4+16*i);
            ui.text(charge+"%",25,9+16*i,-1);
            if(i==0&&Stacks.flag(stack,"vision"))graphics.item(Stacks.of("ic2:nightvision_goggles"),50,4);
            if(i==1&&Suit.jetpack(stack))graphics.item(Stacks.of(Stacks.flag(stack,"hover")?"ic2:jetpack_electric":"ic2:jetpack"),50,20);
        }
        if(mode<2)return;
        int line=83;
        for(var held:new ItemStack[]{p.getMainHandItem(),p.getOffhandItem()}){
            if(held.isEmpty())continue;
            if(line>graphics.guiHeight()-35)break;
            graphics.item(held,5,line-9);
            ui.fit(held.getHoverName().getString(),30,line-5,graphics.guiWidth()/2-32,-1,false);
            for(var note:details(held,p,mode==3)){
                if(line>=graphics.guiHeight()-35)break;
                line+=14;graphics.text(mc.font,note,8,line,-1,true);
            }
            line+=22;
        }
    }
    private static final class Jets extends AbstractTickableSoundInstance {
        final Player wearer;
        Jets(Player p){
            super(FactorySounds.sound("jetpackloop"),SoundSource.PLAYERS,RandomSource.create());
            looping=true;delay=0;volume=.8f;wearer=p;tick();
        }
        @Override public void tick(){
            if(!Suit.flying(wearer)||wearer.isRemoved()||wearer!=Minecraft.getInstance().player){stop();return;}
            x=wearer.getX();y=wearer.getY();z=wearer.getZ();
        }
    }
}
