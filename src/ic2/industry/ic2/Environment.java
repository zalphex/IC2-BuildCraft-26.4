package industry.ic2;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.tags.TagKey;
import net.minecraft.resources.Identifier;
import net.minecraft.core.registries.Registries;

/** Shared dimension wind. The original 3x3 interpolation system is solved in factored form. */
public final class Environment {
    private static final Map<ServerLevel,Wind> WINDS=new WeakHashMap<>();
    private static final TagKey<Biome> SANDY=tag("is_sandy"),HOT=tag("is_hot/overworld"),COLD=tag("is_cold/overworld");
    private static TagKey<Biome> tag(String name){return TagKey.create(Registries.BIOME,Identifier.fromNamespaceAndPath("c",name));}
    public static int distillationPeriod(ServerLevel level,BlockPos pos){
        var b=level.getBiome(pos);
        if(b.is(HOT))return 36;
        if(b.is(COLD))return 144;
        return switch(temperature(level,pos)){case 45->36;case 0->144;default->72;};
    }
    public static int temperature(ServerLevel level,BlockPos pos){
        float c=level.getBiome(pos).value().getBaseTemperature();
        return c>=1.0F?45:c<0.2F?0:25;
    }
    static final class Wind {
        long step=-1;
        int strength;
        Wind(ServerLevel level){strength=5+level.getRandom().nextInt(20);}
        int current(ServerLevel level) {
            if(step!=level.getGameTime()/128) {
                step=level.getGameTime()/128;
                var r=level.getRandom();
                if(r.nextInt(100)<Math.min(10,30-strength))strength++;
                else if(r.nextInt(100)<Math.min(10,strength))strength--;
            }
            return strength;
        }
    }
    public static double wind(ServerLevel level,double y){
        int strength=WINDS.computeIfAbsent(level,Wind::new).current(level);
        double height=level.getMaxY()+1.0,base=Math.max(0,level.getSeaLevel());
        if(base>=height)base=height/2;
        double peak=(base+height)/2,top=height*1.125;
        // P(0)=P(top)=0, P(peak)=1, P'(peak)=0
        double factor=(y*(top-y)/(peak*(top-peak)))*(1+(y-peak)*(2*peak-top)/(peak*(top-peak)));
        return strength*Math.max(0,factor)*(level.isThundering()?1.5:level.isRaining()?1.25:1)*2.4;
    }
    public static double sunlight(ServerLevel level,BlockPos pos){
        if(!level.dimensionType().hasSkyLight())return 0;
        double cycle=Math.floorMod(level.getDefaultClockTime()-6000,24000)/24000.0;
        double angle=(2*cycle+0.5-Math.cos(cycle*Math.PI)/2)/3;
        double power=Math.clamp(Math.cos(angle*Math.PI*2)*2+0.2,0,1);
        var biome=level.getBiome(pos);
        if(!biome.is(Biomes.DESERT)&&!biome.is(SANDY)){
            power*=1-level.getRainLevel(1)*5/16.0;
            power*=1-level.getThunderLevel(1)*5/16.0;
        }
        return power*level.getBrightness(LightLayer.SKY,pos)/15.0;
    }
    private Environment(){}
}
