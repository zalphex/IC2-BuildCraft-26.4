package industry.ic2.client;

import industry.ic2.FluidCatalog;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.FogEnvironment;
import net.neoforged.neoforge.client.extensions.common.IClientFluidExtensions;
import org.joml.Vector4f;

/** Reproduce IC2's per-fluid EXP attenuation in the standard shader.
 * For packs supplying a custom fog equation, also expose an ordinary linear
 * range that has its half-opacity point at exactly the same distance. */
public final class FluidFog implements IClientFluidExtensions {
    private static final float FLAG=-1f/256;
    private static volatile boolean exponential;
    private final int rgb;
    private final float end;
    FluidFog(FluidCatalog.Spec fluid){
        rgb=fluid.color();
        double density=Math.min(Math.abs((double)fluid.density()),20000)/10000;
        end=density==0?0:(float)(2*Math.log(2)/density);
    }
    public static boolean exponential(){return exponential;}
    /** Applied to the stock include in memory. Never replace a resource pack's shader. */
    public static String include(String source, boolean vanilla){
        exponential=false;
        if(!vanilla)return source;
        int function=source.indexOf("float total_fog_value(");
        int start=function<0?-1:source.indexOf('{',function);
        if(start<0||!source.contains("float linear_fog_value("))return source;
        var signature=source.substring(function,start);
        var parameters=java.util.regex.Pattern.compile("\\bfloat\\s+(\\w+)\\b").matcher(signature);
        parameters.find(); // function name
        var names=new String[6];
        for(int i=0;i<names.length;i++){
            if(!parameters.find())return source;
            names[i]=parameters.group(1);
        }
        if(parameters.find())return source;
        String curve="""

                if (%s == -0.00390625 && %s > 0.0) {
                    float ic2Fog = 1.0 - exp2((-2.0 * %s) / %s);
                    return max(ic2Fog, linear_fog_value(%s, %s, %s));
                }
            """.formatted(names[2],names[3],names[0],names[3],names[1],names[4],names[5]);
        exponential=true;
        return source.substring(0,start+1)+curve+source.substring(start+1);
    }
    @Override public void modifyFogColor(Camera camera,float partial,ClientLevel world,int distance,float darken,Vector4f dest){
        dest.set((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,1);
    }
    @Override public void modifyFogRender(Camera camera,FogEnvironment environment,float renderDistance,float partial,FogData data){
        if(end<=0)return;
        data.environmentalStart=exponential?FLAG:0;
        data.environmentalEnd=end;
        data.skyEnd=Math.min(data.skyEnd,end);
        data.cloudEnd=Math.min(data.cloudEnd,end);
    }
}
