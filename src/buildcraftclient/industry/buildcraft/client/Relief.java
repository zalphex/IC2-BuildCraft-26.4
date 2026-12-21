package industry.buildcraft.client;


import industry.buildcraft.*;
import industry.ic2.client.PixelMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Arrays;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.material.MapColor;

/** Orthogonal terrain columns projected through the original 70 degree camera.
 * The height buffer doubles as an exact picking surface. Only dirty maps are rasterized and uploaded. */
final class Relief implements AutoCloseable {
    private static final int W=426,H=200;
    private static final double FOCAL=(H/2)/Math.tan(Math.toRadians(35));
    private final Long2ObjectOpenHashMap<ZoneMap.Tile> chunks=new Long2ObjectOpenHashMap<>();
    private final int[] argb=new int[W*H],xp=new int[W*H],zp=new int[W*H];
    private final float[] depth=new float[W*H];
    private final PixelMap pixels=new PixelMap(W,H);
    double x,z,camera;
    boolean dirty=true;
    Relief(BlockPos pos){x=pos.getX()+.5;z=pos.getZ()+.5;camera=Math.max(256,pos.getY()+40);}
    void add(ZoneMap.Tile tile){chunks.put(ChunkPos.pack(tile.x(),tile.z()),tile);dirty=true;}
    void trim(int cx,int cz){
        chunks.keySet().removeIf((java.util.function.LongPredicate)k->Math.abs(ChunkPos.getX(k)-cx)>ZoneMap.R||Math.abs(ChunkPos.getZ(k)-cz)>ZoneMap.R);
        dirty=true;
    }
    void closeMap(){chunks.clear();dirty=true;}
    @Override public void close(){pixels.close();chunks.clear();}
    private ZoneMap.Tile tile(int a,int b){return chunks.get(ChunkPos.pack(a>>4,b>>4));}
    int height(int a,int b){var t=tile(a,b);return t==null?Short.MIN_VALUE:t.y((a&15)|((b&15)<<4));}
    BlockPos pick(double px,double py){
        int i=(int)Math.floor(px*2),j=(int)Math.floor(py*2);
        if(i<0||j<0||i>=W||j>=H)return null;
        int n=j*W+i;if(depth[n]==Float.NEGATIVE_INFINITY)return null;
        int a=xp[n],b=zp[n];
        return new BlockPos(a,height(a,b),b);
    }
    void draw(GuiGraphicsExtractor graphics,int dx,int dy){pixels.draw(graphics,dx,dy,213,100);}
    void highlight(GuiGraphicsExtractor g,BlockPos p,int dx,int dy){
        double scale=FOCAL*.5/Math.max(1,camera-p.getY()-1);
        int x0=dx+(int)Math.floor(W*.25+(p.getX()-x)*scale),y0=dy+(int)Math.floor(H*.25+(p.getZ()-z)*scale);
        int x1=dx+(int)Math.ceil(W*.25+(p.getX()+1-x)*scale),y1=dy+(int)Math.ceil(H*.25+(p.getZ()+1-z)*scale);
        g.enableScissor(dx,dy,213,100);g.outline(x0,y0,Math.max(1,x1-x0),Math.max(1,y1-y0),0xaaffffff);g.disableScissor();
    }
    private static int mix(int a,int b){
        return ((((a>>16&255)*2+(b>>16&255))/3)<<16)|((((a>>8&255)*2+(b>>8&255))/3)<<8)|((a&255)*2+(b&255))/3;
    }
    private static int scale(int c,int fraction){
        return ((c&0xff00ff)*fraction>>>8&0xff00ff)|((c&0x00ff00)*fraction>>>8&0x00ff00);
    }
    private void hit(int at,float y,int a,int b,int color){
        if(y<=depth[at])return;
        argb[at]=0xff000000|color;xp[at]=a;zp[at]=b;depth[at]=y;
    }
    private void side(boolean vertical,double d,double other,int y,int base,int a,int b,int rgb){
        if(base>=y||base==Short.MIN_VALUE||d==0)return;
        int n=vertical?W:H,m=vertical?H:W;
        double from=n*.5+FOCAL*d/(camera-y-1),to=n*.5+FOCAL*d/(camera-base-1);
        int start=Math.max(0,(int)Math.ceil(Math.min(from,to)-.5)),end=Math.min(n,(int)Math.ceil(Math.max(from,to)-.5));
        for(int i=start;i<end;i++){
            double projection=(i+.5-n*.5)/d;if(projection<=0)continue;
            int lo=Math.max(0,(int)Math.ceil(m*.5+other*projection-.5)),hi=Math.min(m,(int)Math.ceil(m*.5+(other+1)*projection-.5));
            float altitude=(float)(camera-1-FOCAL/projection);
            for(int j=lo;j<hi;j++)hit(vertical?j*W+i:i*W+j,altitude,a,b,rgb);
        }
    }
    private void column(int a,int b,int y,int color){
        if(y>=camera-1)return;
        double scale=FOCAL/(camera-y-1);
        double px=W*.5+(a-x)*scale-.5,pz=H*.5+(b-z)*scale-.5;
        int x0=Math.max(0,(int)Math.ceil(px)),z0=Math.max(0,(int)Math.ceil(pz));
        int x1=Math.min(W,(int)Math.ceil(px+scale)),z1=Math.min(H,(int)Math.ceil(pz+scale));
        int dark=y<height(a,b-1)?182:y>height(a,b-1)?255:223;
        int top=scale(color,dark);
        for(int j=z0;j<z1;j++)for(int i=x0;i<x1;i++)hit(j*W+i,y,a,b,top);
        if(a>x)side(true,a-x,b-z,y,height(a-1,b),a,b,scale(color,145));
        if(a+1<x)side(true,a+1-x,b-z,y,height(a+1,b),a,b,scale(color,145));
        if(b>z)side(false,b-z,a-x,y,height(a,b-1),a,b,scale(color,185));
        if(b+1<z)side(false,b+1-z,a-x,y,height(a,b+1),a,b,scale(color,185));
    }
    void render(BlockPos origin,Zone[] layers,int brush,BlockPos start,BlockPos end,boolean add){
        if(!dirty)return;dirty=false;
        Arrays.fill(depth,Float.NEGATIVE_INFINITY);Arrays.fill(argb,0xff3d434a);
        int active=0;
        for(int i=0;i<16;i++)if((brush<0||brush==i)&&(!layers[i].empty()||brush==i))active|=1<<i;
        int dx=origin.getX(),dz=origin.getZ();
        int x0=0,x1=0,z0=0,z1=0;
        boolean drag=start!=null&&end!=null;
        if(drag){
            x0=Math.min(start.getX(),end.getX());x1=Math.max(x0+1,Math.max(start.getX(),end.getX()));
            z0=Math.min(start.getZ(),end.getZ());z1=Math.max(z0+1,Math.max(start.getZ(),end.getZ()));
        }
        for(var t:chunks.values())for(int i=0;i<256;i++){
            int y=t.y(i),id=t.color(i);if(y==Short.MIN_VALUE||id==0)continue;
            int a=t.x()*16+(i&15),b=t.z()*16+(i>>4);
            int rgb=MapColor.byId(id).col;
            for(int bits=active;bits!=0;bits&=bits-1){
                int n=Integer.numberOfTrailingZeros(bits);
                boolean on=drag&&brush==n&&a>=x0&&a<x1&&b>=z0&&b<z1?add:layers[n].get(a-dx,b-dz);
                if(on)rgb=mix(rgb,Brush.RGB[n]);
            }
            column(a,b,y,rgb);
        }
        for(int j=0;j<H;j++)for(int i=0;i<W;i++)pixels.pixel(i,j,argb[j*W+i]);
        pixels.update();
    }
}
