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


import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Replaces only desert or ocean samples. Underground biomes and all unrelated dimensions
 * still use the base resolver. The session data belongs to the generator instance. */
public final class OilClimate {
    public interface Bound {
        OilClimate buildcraft$fields();
        void buildcraft$bind(OilClimate region);
    }
    public static final ResourceKey<Biome> DESERT=ResourceKey.create(Registries.BIOME,key("oil_desert"));
    public static final ResourceKey<Biome> OCEAN=ResourceKey.create(Registries.BIOME,key("oil_ocean"));
    private static final int[] P=Arrays.stream(rows("simplex").getFirst()).mapToInt(Integer::parseInt).toArray();
    private static final double F=.5*(Math.sqrt(3)-1),G=(3-Math.sqrt(3))/6;
    private static final int[] X={1,-1,1,-1,1,-1,1,-1,0,0,0,0},Z={1,1,-1,-1,0,0,0,0,1,-1,1,-1};
    private final int dx,dz;
    private final Holder<Biome> desert,ocean;
    private final Set<Holder<Biome>> all;
    final OilFields.Planner planner;
    private OilClimate(ServerLevel level,BiomeSource source){
        var registry=level.registryAccess().lookupOrThrow(Registries.BIOME);
        var random=new Random(level.getSeed());dx=random.nextInt(500000)-250000;dz=random.nextInt(500000)-250000;
        var available=new LinkedHashSet<>(source.possibleBiomes());
        desert=Settings.oilDesert.get()&&available.stream().anyMatch(x->x.is(Biomes.DESERT))?registry.getOrThrow(DESERT):null;
        ocean=Settings.oilOcean.get()&&available.stream().anyMatch(x->x.is(BiomeTags.IS_OCEAN))?registry.getOrThrow(OCEAN):null;
        if(desert!=null)available.add(desert);
        if(ocean!=null)available.add(ocean);
        all=Collections.unmodifiableSet(available);
        planner=new OilFields.Planner(level.getSeed());
    }
    static void register(){
        NeoForge.EVENT_BUS.addListener((LevelEvent.Load event)->{
            if(event.getLevel() instanceof ServerLevel w&&Settings.worldGen.get()&&w.dimension().equals(Level.OVERWORLD)){
                var source=w.getChunkSource().getGenerator().getBiomeSource();
                if(source instanceof MultiNoiseBiomeSource&&source instanceof Bound b)b.buildcraft$bind(new OilClimate(w,source));
            }
        });
    }
    public Set<Holder<Biome>> possible(){return all;}
    public Holder<Biome> sample(Holder<Biome> base,int qx,int qz){
        if(desert!=null&&base.is(Biomes.DESERT)&&field(QuartPos.toBlock(qx),QuartPos.toBlock(qz),false))return desert;
        if(ocean!=null&&base.is(BiomeTags.IS_OCEAN)&&field(QuartPos.toBlock(qx),QuartPos.toBlock(qz),true))return ocean;
        return base;
    }
    public boolean field(int x,int z,boolean sea){
        double k=sea?.0005:.001;
        return noise((x+dx)*k,(z+dz)*k)>(sea?.9:.7);
    }
    private static double gradient(int i,int j,double x,double z){
        double f=.5-x*x-z*z;
        if(f<=0)return 0;
        int n=P[(i+P[j&255])&255]%12;
        f*=f;return f*f*(X[n]*x+Z[n]*z);
    }
    public static double noise(double x,double z){
        double skew=(x+z)*F;
        int i=(int)Math.floor(x+skew),j=(int)Math.floor(z+skew);
        double unskew=(i+j)*G;
        double a=x-(i-unskew),b=z-(j-unskew);
        int sx=a>b?1:0,sz=1-sx;
        return 70*(gradient(i,j,a,b)+gradient(i+sx,j+sz,a-sx+G,b-sz+G)+gradient(i+1,j+1,a-1+2*G,b-1+2*G));
    }
}
