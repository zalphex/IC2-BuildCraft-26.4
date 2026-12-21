import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;
import java.util.*;
import java.util.zip.*;

/** Offline counterpart of AtlasSpriteFluid's per-channel interpolation using the three heat strips in the source JAR. */
public final class BcFluidAtlas {
    public static void main(String[] args) throws Exception {
        Path out=Path.of(args[1]);
        if(args[0].equals("frames")){
            try(var files=Files.list(out)){
                for(var path:files.toList()){
                    var image=ImageIO.read(path.toFile());
                    var frame=image.getSubimage(0,0,image.getWidth(),image.getWidth());
                    ImageIO.write(frame,"png",path.toFile());
                    var check=ImageIO.read(path.toFile());
                    for(int y=0;y<frame.getHeight();y++)for(int x=0;x<frame.getWidth();x++)
                        if(check.getRGB(x,y)!=image.getRGB(x,y))throw new AssertionError(path+" at "+x+","+y);
                }
            }
            return;
        }
        try(var archive=new ZipFile(args[0])){
            // The source is in 16 px units. Preserve every used animation
            // pixel, and repeat the pump tube's 8 px end pixels on a 16 px grid.
            for(String line:Files.readAllLines(out.resolve("sheets.tsv"))){
                var fields=line.split("\t");
                try(var in=archive.getInputStream(archive.getEntry(fields[0]))){
                    var original=ImageIO.read(in);
                    int frames=Integer.parseInt(fields[1]),w=original.getWidth(),scale=16/w;
                    if(w*scale!=16||original.getHeight()<w*frames)throw new IllegalArgumentException(fields[0]);
                    var sprite=new BufferedImage(16,16*frames,BufferedImage.TYPE_INT_ARGB);
                    for(int y=0;y<16*frames;y++)for(int x=0;x<16;x++)
                        sprite.setRGB(x,y,original.getRGB(x/scale,y/scale));
                    Path path=out.resolve("sheet-"+fields[2]+".png");
                    ImageIO.write(sprite,"png",path.toFile());
                    var check=ImageIO.read(path.toFile());
                    for(int y=0;y<16*frames;y++)for(int x=0;x<16;x++)
                        if(check.getRGB(x,y)!=original.getRGB(x/scale,y/scale))
                            throw new AssertionError(fields[0]+" at "+x+","+y);
                }
            }
            var templates=new HashMap<String,BufferedImage>();
            for(String line:Files.readAllLines(out.resolve("list.tsv"))){
                var data=line.split("\t");int cold=Integer.parseInt(data[2]),hot=Integer.parseInt(data[3]);
                for(String part:List.of("still","flow")){
                    String key="assets/buildcraftenergy/textures/blocks/fluids/heat_"+data[1]+"_"+part+".png";
                    var pattern=templates.get(key);
                    if(pattern==null)try(var input=archive.getInputStream(archive.getEntry(key))){
                        pattern=ImageIO.read(input);templates.put(key,pattern);
                    }
                    int w=pattern.getWidth(),h=pattern.getHeight();
                    var atlas=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
                    for(int y=0;y<h;y++)for(int x=0;x<w;x++){
                        int sample=pattern.getRGB(x,y),rgba=0xff000000;
                        for(int shift=0;shift<24;shift+=8){
                            int value=(sample>>>shift)&255;
                            int dark=(cold>>>shift)&255,light=(hot>>>shift)&255;
                            rgba|=((dark*(256-value)+light*value)/256)<<shift;
                        }
                        atlas.setRGB(x,y,rgba);
                    }
                    ImageIO.write(atlas,"png",out.resolve(data[0]+"_"+part+".png").toFile());
                }
            }
        }
    }
}
