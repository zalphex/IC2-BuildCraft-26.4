package industry.ic2.client;


import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.resources.Identifier;

/** Lifetime is tied to the open screen. Paths are unique so a closing screen cannot release another's image. */
public final class PixelMap implements AutoCloseable {
    private static long serial;
    private final Identifier location;
    private final NativeImage image;
    private final TextureResources resources;
    private boolean closed;
    public PixelMap(int width,int height){
        location=Identifier.fromNamespaceAndPath("ic2","live/map_"+(++serial));
        image=new NativeImage(width,height,false);
        var device=RenderSystem.getDevice();
        var texture=device.createTexture(location::toString,GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,
            GpuFormat.RGBA8_UNORM,width,height,1,1);
        resources=new TextureResources(texture,device.createTextureView(texture),RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST));
        Minecraft.getInstance().getTextureManager().registerProvider(location,new ExternalTextureProvider(resources));
    }
    public void pixel(int x,int y,int argb){image.setPixel(x,y,argb);}
    public void update(){image.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(),resources.texture());}
    public void draw(GuiGraphicsExtractor graphics,int x,int y,int w,int h){
        graphics.blit(GuiPipeline.TEXTURED,location,x,y,0,0,w,h,image.getWidth(),image.getHeight(),image.getWidth(),image.getHeight());
    }
    @Override public void close(){
        if(closed)return;closed=true;
        Minecraft.getInstance().getTextureManager().release(location);
        resources.close();image.close();
    }
}
