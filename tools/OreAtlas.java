import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;
import java.util.*;
import java.util.zip.*;

/** Generate the new host-rock sprites. The coloured inclusions in tin/lead/uranium
 * are copied pixel-for-pixel from the supplied IC2 textures. */
public final class OreAtlas {
    private static final String[] DEEP={
        "2423332215534322","1312222143332133","0211101032111020","5054343210423231",
        "3233222140143441","2232211130121110","1010011230101001","4325043322124534",
        "3122042233133223","2211022111121112","0011021011110011","3323225454034322",
        "2321223231013222","1122132111022211","1221112221001121","1100021221011101"};
    private static final int[] SLATE={0x303036,0x3f3f46,0x4c4c51,0x56565d,0x626267,0x6d6d73};
    // Short, angular silver crystals distinguish iridium from tin in both host rocks.
    private static final String[] CRYSTALS={
        "................","....34..........","...3621.....34..","..2421.....3621.",
        "...11.......11..","........4.......",".......351......","......4621......",
        "..4...321....4..",".351...1....351.",".431.......2421.","..1...3.....11..",
        ".....461........","....251.....34..",".....1.....231..","............1..."};
    private static final int[] METAL={0,0x474958,0x747b8f,0xa9a9b5,0xc0c7d7,0xddedf2,0xf5ffff};
    private static final Set<Integer> GREYS=Set.of(0x7f7f7f,0x747474,0x8f8f8f,0x686868);
    public static void main(String[] args)throws Exception{
        Path out=Path.of(args[1]);
        try(var archive=new ZipFile(args[0])){
            // 26.4 warns when the source sheet contains unused animation frames.
            // Retain every referenced pixel and the unmodified timing sequence.
            Path frames=Files.createDirectory(out.resolve("frames"));
            for(int i=2;i<args.length;i+=2){
                String file=args[i];int count=Integer.parseInt(args[i+1]);
                try(var in=archive.getInputStream(archive.getEntry(file))){
                    var image=ImageIO.read(in);
                    int width=image.getWidth();
                    if(image.getHeight()<=count*width)continue;
                    var retained=image.getSubimage(0,0,width,width*count);
                    var path=frames.resolve(Path.of(file).getFileName());
                    ImageIO.write(retained,"png",path.toFile());
                    var check=ImageIO.read(path.toFile());
                    for(int y=0;y<width*count;y++)for(int x=0;x<width;x++)
                        if(check.getRGB(x,y)!=image.getRGB(x,y))throw new AssertionError(file+" at "+x+","+y);
                }
            }
            for(String metal:List.of("lead","tin","uranium")){
                String old="assets/ic2/textures/blocks/resource/"+metal+"_ore.png";
                BufferedImage base;
                try(var in=archive.getInputStream(archive.getEntry(old))){base=ImageIO.read(in);}
                var deep=new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);
                var iridium=new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);
                var rare=new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);
                for(int y=0;y<16;y++)for(int x=0;x<16;x++){
                    int sample=base.getRGB(x,y)&0xffffff;
                    int rock=SLATE[DEEP[y].charAt(x)-'0'];
                    boolean stone=GREYS.contains(sample);
                    deep.setRGB(x,y,0xff000000|(stone?rock:sample));
                    int silver=CRYSTALS[y].charAt(x)-'0';
                    int host=stone?sample:((x^y)%3==1?0x747474:0x7f7f7f);
                    iridium.setRGB(x,y,0xff000000|(silver>0?METAL[silver]:host));
                    rare.setRGB(x,y,0xff000000|(silver>0?METAL[silver]:rock));
                }
                ImageIO.write(deep,"png",out.resolve("deepslate_"+metal+"_ore.png").toFile());
                if(metal.equals("tin")){
                    ImageIO.write(iridium,"png",out.resolve("iridium_ore_block.png").toFile());
                    ImageIO.write(rare,"png",out.resolve("deepslate_iridium_ore.png").toFile());
                }
            }
        }
    }
}
