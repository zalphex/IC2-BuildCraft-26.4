import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Locale;
import javax.imageio.ImageIO;

// Read-only probe of the 1120 x 720 factory scene from the independent client.
public final class ScanPixels {
    static double green(BufferedImage image,int left,int top,int width,int height){
        long sum=0;
        for(int x=left;x<left+width;x++)for(int y=top;y<top+height;y++){
            int pixel=image.getRGB(x,y);
            sum+=2*((pixel>>>8)&255)-(pixel&255)-((pixel>>>16)&255);
        }
        return sum/(2d*width*height);
    }
    public static void main(String[] args)throws Exception{
        for(String id:args){
            boolean mask=!id.startsWith("+");
            if(!mask)id=id.substring(1);
            double[] building=new double[6],obstacle=new double[6];
            int i=0;
            for(int frame:new int[]{28,44,68,104,144,204}){
                var image=ImageIO.read(new File(".dev/clientcheck/"+id+"/architect-"+frame+".png"));
                if(image.getWidth()!=1120||image.getHeight()!=720)throw new IllegalArgumentException("Unexpected dimensions");
                building[i]=green(image,630,208,150,240);
                obstacle[i++]=green(image,435,205,127,82);
            }
            double lit=building[1]-building[0],fade=building[2]-building[0],wall=obstacle[1]-obstacle[0];
            double residual=building[3]-building[0],inside=building[4]-building[5];
            System.out.printf(Locale.ROOT,"%s mask=%s grid=%.2f fade=%.2f wall=%.2f residual=%.2f interior=%.2f%n",id,mask,lit,fade,wall,residual,inside);
            if(!(lit>fade&&fade>4&&Math.abs(residual)<2&&inside>5&&(mask?Math.abs(wall)<2:wall>5)))
                throw new AssertionError("Unexpected occlusion or lifetime in "+id);
        }
    }
}
