package industry.ic2.client;

import java.util.*;
import industry.ic2.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Audio follows the client's block entities. No world scans, repeating sound packets or tickets for idle machines. */
public final class PlantAudio {
    private static final Map<Machine,Emitter> tracked=new IdentityHashMap<>();
    private static final Map<String,Track> tracks=new HashMap<>();
    private static final RandomSource RANDOM=RandomSource.create();
    private static Audio jet,tool;
    private static int clock;
    private static final ArrayList<Emitter> audible=new ArrayList<>();
    private static final Comparator<Emitter> NEAREST=Comparator.comparingDouble((Emitter e)->e.distance)
        .thenComparingLong(e->e.machine.getBlockPos().asLong());
    private record Track(SoundEvent start,SoundEvent main,SoundEvent stop){}
    private PlantAudio(){}
    public static boolean playing(Machine m){var e=tracked.get(m);return e!=null&&e.playing;}
    private static SoundEvent sound(String id){return id==null?null:FactorySounds.sound(id);}
    private static void track(String name,String start,String loop,String stop){tracks.put(name,new Track(sound(start),sound(loop),sound(stop)));}
    public static void add(String key,SoundEvent start,SoundEvent loop,SoundEvent stop){tracks.put(key,new Track(start,loop,stop));}
    static void register(){
        Machine.clientLoaded=m->{
            var track=tracks.get(m instanceof IndustrialMachine?m.id:"buildcraft:"+m.id);
            if(track!=null)tracked.put(m,new Emitter(track,m));
        };
        NeoForge.EVENT_BUS.addListener(PlantAudio::tick);
    }
    static void initialize(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent e){
        e.enqueueWork(()->{
            for(var name:List.of("generator","geothermal_generator","semifluid_generator","water_generator","wind_generator",
                    "iron_furnace","compressor","extractor","macerator","recycler","miner","pump","teleporter","terraformer",
                    "nuclear_reactor","mass_fabricator","matter_generator")){
                track(name,null,switch(name){
                    case "generator"->"generatorloop";
                    case "geothermal_generator","semifluid_generator"->"geothermalloop";
                    case "water_generator"->"watermillloop";
                    case "wind_generator"->"windgenloop";
                    case "iron_furnace"->"ironfurnaceop";
                    case "teleporter"->"telechargedloop";
                    case "terraformer"->"terraformergenericloop";
                    case "nuclear_reactor"->"nuclearreactorloop";
                    case "mass_fabricator","matter_generator"->"massfabloop";
                    default->name+"op";
                },null);
            }
            track("electric_furnace","electrofurnacestart","electrofurnaceloop","electrofurnacestop");
            track("induction_furnace","inductionstart","inductionloop","inductionstop");
        });
    }
    private static final class Audio extends AbstractTickableSoundInstance {
        final SoundEvent key;
        final boolean follow;
        int since;
        final int range=AudioSettings.range();
        @Override public boolean resolveAndSelectSound(SoundManager manager){
            if(!super.resolveAndSelectSound(manager))return false;
            sound=AudioSettings.distance(sound,range);return true;
        }
        @Override public float getVolume(){return super.getVolume()*AudioSettings.volume();}
        Audio(SoundEvent sound,Vec3 at,boolean loop,boolean follow){
            super(sound,follow?SoundSource.PLAYERS:SoundSource.BLOCKS,RANDOM);
            key=sound;this.follow=follow;volume=1;looping=loop;set(at);since=clock;
        }
        private void set(Vec3 at){x=at.x;y=at.y;z=at.z;}
        @Override public void tick(){
            if(follow){
                var p=Minecraft.getInstance().player;
                if(p==null){stop();return;}
                set(p.position());
            }
        }
        void cancel(SoundManager manager){stop();manager.stop(this);}
        boolean alive(SoundManager manager){return !isStopped()&&manager.isActive(this);}
    }
    private static Audio play(SoundManager manager,SoundEvent sound,Vec3 at,boolean loop,boolean person){
        if(sound==null||AudioSettings.limit()==0)return null;
        var a=new Audio(sound,at,loop,person);manager.play(a);return a;
    }
    private static Audio ensure(SoundManager manager,Audio current,SoundEvent sound,Vec3 at,boolean player){
        if(current!=null&&(current.key!=sound||current.range!=AudioSettings.range())){current.cancel(manager);current=null;}
        if(sound==null)return null;
        if(current==null||clock-current.since>60&&!current.alive(manager))return play(manager,sound,at,true,player);
        return current;
    }
    private static final class Emitter {
        final Track track;final Vec3 center;
        Audio first,main,extra;
        boolean playing;
        final Machine machine;
        double distance;
        Emitter(Track track,Machine m){this.track=track;machine=m;center=Vec3.atCenterOf(m.getBlockPos());}
        int band(){return machine instanceof MotorSound source?source.soundBand():1;}
        boolean hasSecond(){return machine instanceof Reactor||machine instanceof Fabricator&&band()==2;}
        void stop(SoundManager manager,boolean audible){
            if(first!=null)first.cancel(manager);
            if(main!=null)main.cancel(manager);
            if(extra!=null)extra.cancel(manager);
            if(audible&&playing)play(manager,track.stop,center,false,false);
            first=main=extra=null;playing=false;
        }
        void update(SoundManager manager,boolean second){
            int band=band();var m=machine;
            if(!playing){playing=true;first=play(manager,track.start,center,false,false);}
            if(first!=null){
                if(first.since==clock||first.alive(manager))return;
                first=null;
            }
            main=ensure(manager,main,track.main,center,false);
            if(!second){extra=ensure(manager,extra,null,center,false);return;}
            if(m instanceof Reactor)extra=ensure(manager,extra,sound(band==1?"geigerloweu":band==2?"geigermedeu":"geigerhigheu"),center,false);
            if(m instanceof Fabricator)extra=ensure(manager,extra,band==2?sound("massfabscrapsolo"):null,center,false);
        }
    }
    private static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();var p=mc.player;var manager=mc.getSoundManager();
        if(mc.level==null||p==null){
            audible.clear();
            if(!tracked.isEmpty()){for(var e:tracked.values())e.stop(manager,false);tracked.clear();}
            if(jet!=null)jet.cancel(manager);
            if(tool!=null)tool.cancel(manager);
            jet=tool=null;
            return;
        }
        if(mc.isPaused())return;
        clock++;
        int budget=AudioSettings.limit();
        var hand=p.getMainHandItem();
        var sound=hand.is(Stacks.ic("chainsaw"))&&Charge.get(hand)>=100?sound("chainsawidle"):
            hand.is(Stacks.ic("nano_saber"))&&PowerTools.active(hand)?sound("nanosabreidle"):null;
        if(budget==0)sound=null;
        if(budget>0&&tool!=null&&tool.key!=sound&&tool.key==sound("chainsawidle"))play(manager,sound("chainsawstop"),p.position(),false,true);
        tool=ensure(manager,tool,sound,p.position(),true);
        jet=ensure(manager,jet,budget>0&&Suit.flying(p)?sound("jetpackloop"):null,p.position(),true);
        if((clock&3)!=0)return;
        if(tool!=null)budget--;
        if(jet!=null)budget--;
        int radius=AudioSettings.range(),total=0;
        var origin=p.position();
        for(var it=tracked.entrySet().iterator();it.hasNext();){
            var entry=it.next();var m=entry.getKey();var e=entry.getValue();
            if(m.isRemoved()||m.getLevel()!=mc.level){
                e.stop(manager,false);it.remove();continue;
            }
            if(!m.running()||e.band()<=0){
                if(e.playing)e.stop(manager,budget>0);
                continue;
            }
            e.distance=origin.distanceToSqr(e.center);
            if(budget==0||e.distance>=(double)radius*radius){
                if(e.playing)e.stop(manager,false);
            }else{
                audible.add(e);
                total+=e.hasSecond()?2:1;
            }
        }
        if(total>budget)audible.sort(NEAREST);
        for(var e:audible){
            if(budget<=0){if(e.playing)e.stop(manager,false);continue;}
            boolean second=budget>=2&&e.hasSecond();
            e.update(manager,second);
            budget-=second?2:1;
        }
        audible.clear();
    }
}
