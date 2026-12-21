package industry.ic2.client;


import industry.ic2.*;
import java.util.*;
import java.util.regex.Pattern;
import java.nio.file.*;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiItemAtlas;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.textures.*;

/** Draw live models in a one-slot GUI atlas, not over the player's window. One readback in flight. */
final class SpriteExport {
    private static final org.slf4j.Logger LOG=com.mojang.logging.LogUtils.getLogger();
    private static Session job;
    private static final class Session {
        final Path directory;
        final ArrayDeque<ItemStack> pending;
        final int size;
        int count;
        boolean busy;
        Session(Path path,ArrayDeque<ItemStack> items,int size){directory=path;pending=items;this.size=size;}
    }
    static void register(){
        IndustrialCommands.localSprites=(name,size)->Minecraft.getInstance().execute(()->begin(name,size));
        NeoForge.EVENT_BUS.addListener(SpriteExport::render);
    }
    private static void message(String text){
        var mc=Minecraft.getInstance();
        if(mc.player!=null)mc.player.sendSystemMessage(Component.literal("IC2 · "+text));
    }
    static int stop(){
        if(job==null)return 0;
        job.pending.clear();return 1;
    }
    static int begin(String filter,int size){
        if(job!=null||size<1||size>4096||filter.length()>128)return 0;
        Integer meta=null;
        int at=filter.lastIndexOf('@');
        if(at>=0){
            try{meta=Integer.valueOf(filter.substring(at+1));}
            catch(NumberFormatException ex){return 0;}
            filter=filter.substring(0,at);
        }
        var pattern=Pattern.compile("^"+Pattern.quote(filter).replace("*","\\E.*\\Q")+"$");
        var queue=new ArrayDeque<ItemStack>();
        for(var item:BuiltInRegistries.ITEM){
            if(item==Items.AIR)continue;
            var stack=new ItemStack(item);
            String key=Stacks.id(stack),old=IngredientNames.legacy(stack);
            if(!pattern.matcher(key).matches()&&!pattern.matcher(old).matches()&&!pattern.matcher(old.split("#",2)[0]).matches())continue;
            if(meta!=null&&IngredientNames.meta(stack)!=meta)continue;
            queue.addLast(stack);
        }
        if(queue.isEmpty()){message("∅");return 0;}
        try{
            var path=Files.createTempDirectory(Minecraft.getInstance().gameDirectory.toPath(),"ic2-sprites-");
            job=new Session(path,queue,size);message(queue.size()+" → "+path.getFileName()+" · /ic2c cancel");return queue.size();
        }catch(IOException ex){LOG.error("Creating IC2 sprite directory",ex);return 0;}
    }
    private static void render(RenderFrameEvent.Post event){
        var batch=job;if(batch==null||batch.busy)return;
        var mc=Minecraft.getInstance();
        if(mc.player==null||batch.pending.isEmpty()){
            job=null;message("✓ "+batch.count+" → "+batch.directory.getFileName());return;
        }
        var stack=batch.pending.removeFirst();int size=batch.size;
        String name=Stacks.id(stack).replaceAll("[^a-z0-9._-]","_");
        var path=batch.directory.resolve(name+".png");
        var state=new TrackingItemStackRenderState();
        mc.getItemModelResolver().updateForTopItem(state,stack,ItemDisplayContext.GUI,mc.level,mc.player,0);
        if(state.isEmpty())return;
        batch.busy=true;
        RenderSystem.backupProjectionMatrix();
        try(var atlas=new GuiItemAtlas(mc.gameRenderer.featureRenderDispatcher(),size,size)){
            atlas.tryPrepareFor(Set.of(state.getModelIdentity()));
            var slot=atlas.getOrUpdate(state);
            if(slot==null){batch.busy=false;return;}
            copy(batch,path,slot.textureView());
            atlas.endFrame();
        }catch(RuntimeException ex){job=null;LOG.error("Rendering IC2 sprite {}",name,ex);message("× "+name);}
        finally{RenderSystem.restoreProjectionMatrix();}
    }
    private static void copy(Session batch,Path path,GpuTextureView view){
        var device=RenderSystem.getDevice();
        int n=batch.size;
        var encoder=device.createCommandEncoder();
        try(var target=device.createTexture("IC2 sprite",GpuTexture.USAGE_COPY_SRC|GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_RENDER_ATTACHMENT,
                GpuFormat.RGBA8_UNORM,n,n,1,1);var dest=device.createTextureView(target)){
            encoder.clearColorTexture(target,new org.joml.Vector4f());
            try(var pass=encoder.createRenderPass(()->"IC2 sprite export",RenderPassLayouts.COLOR_ONLY,dest)){
                pass.setPipeline(RenderSystem.getCompiledPipeline(RenderPipelines.ENTITY_OUTLINE_BLIT,pass.activeSubpass()));
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("InSampler",view,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                pass.draw(3,1,0,0);
            }
            var buffer=device.createBuffer(()->"IC2 sprite readback",GpuBuffer.USAGE_MAP_READ|GpuBuffer.USAGE_COPY_DST,4L*n*n);
            try{
                encoder.copyTextureToBuffer(target,buffer,0,0);
                RenderSystem.queueFencedTask(()->write(batch,buffer,path));
            }catch(RuntimeException ex){buffer.close();throw ex;}
        }
    }
    private static void write(Session batch,GpuBuffer buffer,Path path){
        int n=batch.size;
        try(buffer;var mapped=buffer.map(true,false);var icon=new NativeImage(n,n,false)){
            var pixels=mapped.data();
            for(int y=0;y<n;y++)for(int x=0;x<n;x++)icon.setPixelABGR(x,n-1-y,pixels.getInt(4*(y*n+x)));
            icon.writeToFile(path);
            batch.count++;
        }catch(RuntimeException|IOException ex){LOG.error("Writing IC2 sprite",ex);batch.pending.clear();message("× "+path.getFileName());}
        finally{batch.busy=false;}
    }
    private SpriteExport(){}
}
