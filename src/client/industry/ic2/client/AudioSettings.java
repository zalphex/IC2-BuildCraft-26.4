package industry.ic2.client;

import net.minecraft.client.resources.sounds.*;
import net.minecraft.client.sounds.*;
import net.minecraft.sounds.SoundSource;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.common.*;

/** Applied to the sound chosen by the player's current resource pack. */
final class AudioSettings {
    private static final ModConfigSpec.Builder BUILDER=new ModConfigSpec.Builder();
    private static final ModConfigSpec.BooleanValue ENABLED=BUILDER.define("audio.enabled",true);
    private static final ModConfigSpec.DoubleValue VOLUME=BUILDER.defineInRange("audio.volume",1.0,0.0,1.0);
    private static final ModConfigSpec.DoubleValue DISTANCE=BUILDER.defineInRange("audio.fadeDistance",16.0,1.0,1024.0);
    private static final ModConfigSpec.IntValue LIMIT=BUILDER.comment("Values below seven mute IndustrialCraft sounds.")
        .defineInRange("audio.maxSourceCount",32,0,4096);
    private static final ModConfigSpec SPEC=BUILDER.build();
    private AudioSettings(){}
    static void register(ModContainer container){
        container.registerConfig(ModConfig.Type.CLIENT,SPEC,"ic2-client.toml");
        NeoForge.EVENT_BUS.addListener(AudioSettings::play);
    }
    static int limit(){
        if(!SPEC.isLoaded())return 32;
        int n=LIMIT.getAsInt();
        return ENABLED.getAsBoolean()&&n>=7&&VOLUME.getAsDouble()>0?n:0;
    }
    static int range(){return (int)Math.round(1.2*(SPEC.isLoaded()?DISTANCE.getAsDouble():16));}
    static float volume(){return SPEC.isLoaded()?(float)VOLUME.getAsDouble():1;}
    static Sound distance(Sound source,int range){
        if(source==null||source.getAttenuationDistance()==range)return source;
        return new Sound(source.getLocation(),source.getVolume(),source.getPitch(),source.getWeight(),source.getType(),
            source.shouldStream(),source.shouldPreload(),range);
    }
    private static void play(PlaySoundEvent event){
        var s=event.getSound();
        if(s==null||!s.getIdentifier().getNamespace().equals("ic2"))return;
        if(limit()==0)event.setSound(null);
        else if(s instanceof SimpleSoundInstance&& !s.isRelative())event.setSound(new OneShot(s));
    }
    // Before sound selection getVolume/getPitch may not yet be sampled. Delegate selection first.
    private static final class OneShot implements SoundInstance {
        final SoundInstance original;
        Sound selected;
        OneShot(SoundInstance s){original=s;}
        @Override public boolean resolveAndSelectSound(SoundManager manager){
            if(!original.resolveAndSelectSound(manager))return false;
            selected=distance(original.getSound(),range());
            return true;
        }
        @Override public Sound getSound(){return selected;}
        @Override public WeighedSoundEvents getSoundEvent(){return original.getSoundEvent();}
        @Override public SoundSource getSource(){return original.getSource();}
        @Override public net.minecraft.resources.Identifier getIdentifier(){return original.getIdentifier();}
        @Override public boolean isLooping(){return original.isLooping();}
        @Override public boolean isRelative(){return original.isRelative();}
        @Override public int getDelay(){return original.getDelay();}
        @Override public float getVolume(){return original.getVolume()*volume();}
        @Override public float getPitch(){return original.getPitch();}
        @Override public double getX(){return original.getX();}
        @Override public double getY(){return original.getY();}
        @Override public double getZ(){return original.getZ();}
        @Override public Attenuation getAttenuation(){return original.getAttenuation();}
        @Override public boolean canPlaySound(){return original.canPlaySound();}
        @Override public boolean canStartSilent(){return original.canStartSilent();}
    }
}
