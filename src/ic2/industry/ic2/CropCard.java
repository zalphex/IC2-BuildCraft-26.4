package industry.ic2;


import java.util.*;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.TooltipDisplay;
import static industry.ic2.Stacks.*;

/** Immutable species definitions. The mutable genes belong to the seed bag or crop, never the species. */
public final class CropCard {
    static final Map<String,CropCard> cards=new LinkedHashMap<>();
    static final Map<String,Seed> base=new HashMap<>();
    static final CropCard[] ordered;
    static final int visuals;
    public final String name,group,author,root;
    public final int tier,maximum,after,optimal,speed,first;
    public final List<String> traits;
    private final String product;
    private final String[] special;
    private final int[] properties=new int[5];
    private final int[] weights;
    private final int index;
    static {
        var rows=Content.rows(CropCard.class,"ic2-crops.tsv");
        int count=2;
        for(var fields:rows){
            var card=new CropCard(fields,rows.size());
            if(card.first!=count)throw new IllegalStateException(card.name);
            count+=card.maximum;
            cards.put(card.name,card);
        }
        visuals=count;ordered=cards.values().toArray(CropCard[]::new);
        for(var next:ordered)for(var old:ordered)next.weights[old.index]=next.weight(old);
        for(var row:Content.rows(CropCard.class,"ic2-seeds.tsv"))
            base.put(key(row[0]),new Seed(cards.get(row[1]),n(row[2]),n(row[3]),n(row[4]),n(row[5]),0));
    }
    private static String key(String name){return name.contains(":")?name:"minecraft:"+name;}
    private static int n(String value){return Integer.parseInt(value);}
    private CropCard(String[] a,int count){
        name=a[0];group=a[1];author=a[2];tier=n(a[3]);
        for(int i=0;i<5;i++)properties[i]=n(a[4+i]);
        traits=List.of(a[9].split(","));maximum=n(a[10]);product=key(a[11]);
        after=n(a[12]);optimal=n(a[13]);speed=n(a[14]);special=a[15].isEmpty()?new String[0]:a[15].split(",");
        root=a[16];first=n(a[17]);weights=new int[count];index=cards.size();
    }
    public static CropCard byName(String name){return cards.get(name);}
    public boolean enabled(){
        return name.equals("weed")||!Balance.ready()||!Balance.DISABLED_CROPS.get().contains("ic2:"+name);
    }
    public static Collection<CropCard> all(){return cards.values().stream().filter(CropCard::enabled).toList();}
    public Component label(){return Component.translatableWithFallback("ic2.crop."+name,name.replace('_',' '));}
    private int weight(CropCard old){
        if(old==this)return 500;
        int n=0;
        for(int i=0;i<5;i++)n+=2-Math.abs(properties[i]-old.properties[i]);
        for(var a:traits)for(var b:old.traits)if(a.equalsIgnoreCase(b))n+=5;
        int delta=tier-old.tier;
        if(delta>1)n-=2*delta;
        if(delta< -3)n+=delta;
        return Math.max(n,0);
    }
    public int chance(CropCard parent){return weights[parent.index];}
    boolean crosses(int stage){return group.equals("generic")?stage+2>maximum:stage>=3;}
    boolean grows(Crop c){
        if(c.stage>=maximum)return false;
        switch(group){
            case "metal":return c.stage!=maximum-1||c.hasMetal(root);
            case "mushroom":return c.water()>0;
            case "sapling","vanilla":return c.light()>=9;
            case "flower":return c.light()>=12;
        }
        return switch(name){
            case "venomilia"->c.stage==5||c.light()>=12;
            case "redwheat"->c.light()>=5&&c.light()<=10;
            case "coffee","hops","potato","flax"->c.light()>=9;
            case "cocoa"->c.nutrition()>=3;
            case "eatingplant"->c.light()>10&&(c.stage<3||c.below(net.minecraft.world.level.block.Blocks.LAVA));
            default->true;
        };
    }
    boolean ripe(int size){
        return switch(name){
            case "weed"->false;
            case "venomilia","coffee"->size>=4;
            case "reed","stickreed"->size>1;
            case "potato"->size>=3;
            case "eatingplant"->size>=4&&size<6;
            default->size==maximum;
        };
    }
    int duration(Crop c){
        int size=c.stage;
        switch(group){
            case "metal":return maximum==4?(size==3?2000:800):(size==4?2200:750);
            case "mushroom":return 200;
            case "flower":return size==3?600:400;
            case "sapling":return size>=4?150:600;
        }
        return switch(name){
            case "weed"->300;
            case "redwheat","hops"->600;
            case "pumpkin"->size==3?600:200;
            case "melon"->size==3?700:250;
            case "cocoa"->size==3?900:400;
            case "coffee"->size==3?700:size==4?2100:1400;
            case "reed"->200;
            case "stickreed"->size==4?400:100;
            case "venomilia"->size>=3?600:400;
            case "eatingplant"->(int)(tier*200/(c.fastPredator()?1.5F:1F)/(1F+c.air/10F));
            default->tier*speed;
        };
    }
    int influence(int humidity,int food,int air){
        return switch(name){
            case "cocoa"->(int)(humidity*.8+food*1.3+air*.9);
            case "coffee"->(int)(humidity*.4+food*1.4+air*1.2);
            case "reed","stickreed"->(int)(humidity*1.2+food+air*.8);
            case "pumpkin","melon"->(int)(humidity*1.1+food*.9+air);
            default->humidity+food+air;
        };
    }
    double yieldRate(){
        return switch(name){
            case "nether_wart"->2;case "terra_wart"->.8;case "redwheat"->.5;
            default->Math.pow(.95,tier)*(group.equals("metal")&&maximum==4?.5:1);
        };
    }
    void produce(Crop c,List<ItemStack> into){
        if(name.equals("coffee")&&c.stage==4)return;
        var rng=c.getLevel().getRandom();
        int start=into.size();
        var main=switch(name){
            case "potato"->c.stage>=4&&rng.nextInt(20)==0?of("minecraft:poisonous_potato"):of(product);
            case "melon"->rng.nextInt(3)==0?of("minecraft:melon"):of(product,rng.nextInt(4)+2);
            case "reed","stickreed"->c.stage<=3?of("minecraft:sugar_cane",c.stage-1):of(product);
            case "venomilia"->c.stage==5?of("ic2:grin_powder"):of(product);
            case "redwheat"->!c.powered()&&!rng.nextBoolean()?of("minecraft:wheat"):of(product);
            default->of(product);
        };
        into.add(main);
        if(group.equals("sapling")){
            if(rng.nextInt(100)>=75)into.add(of(key(name)));
            if(name.equals("oak_sapling")&&rng.nextInt(100)>=75)into.add(of("minecraft:apple"));
        }else if(special.length>0){
            int index=rng.nextInt(special.length*2+2);
            if(index<special.length)into.add(of(key(special[index])));
        }
        for(int i=start;i<into.size();i++)if(rng.nextInt(100)<=c.gain)into.get(i).grow(1);
    }
    public record Seed(CropCard card,int stage,int growth,int gain,int resistance,int scan){
        public Seed {
            Objects.requireNonNull(card);
            stage=Math.clamp(stage,1,card.maximum);growth=Math.clamp(growth,0,31);gain=Math.clamp(gain,0,31);
            resistance=Math.clamp(resistance,0,31);scan=Math.clamp(scan,0,4);
        }
        public ItemStack bag(){
            ItemStack s=of("ic2:crop_seed_bag");
            update(s,t->{
                t.putString("crop",card.name);t.putInt("growth",growth);t.putInt("gain",gain);
                t.putInt("resistance",resistance);t.putInt("scan",scan);
            });
            return s;
        }
        public static Seed from(ItemStack s){
            if(!s.is(ic("crop_seed_bag"))){
                var seed=base.get(id(s));
                return seed!=null&&seed.card.enabled()?seed:null;
            }
            var tag=data(s);var card=cards.get(tag.getStringOr("crop",""));
            if(card==null||!card.enabled())return null;
            return new Seed(card,1,tag.getIntOr("growth",0),tag.getIntOr("gain",0),tag.getIntOr("resistance",0),tag.getIntOr("scan",0));
        }
    }
    static final class Bag extends Item {
        Bag(Properties p){super(p.stacksTo(1));}
        @Override public Component getName(ItemStack stack){
            var seed=Seed.from(stack);
            var label=seed==null?Component.translatable("ic2.crop.invalid"):seed.scan()==0?Component.translatable("ic2.crop.unknown"):seed.card().label();
            return Component.translatableWithFallback("ic2.crop.seeds","%s Seeds",label);
        }
        @Override public void appendHoverText(ItemStack s,TooltipContext c,TooltipDisplay display,Consumer<Component> out,TooltipFlag flags){
            var seed=Seed.from(s);
            if(seed==null||seed.scan()<1)return;
            if(seed.scan()>=4)out.accept(Component.literal("§2Gr §7"+seed.growth()+"  §6Ga §7"+seed.gain()+"  §3Re §7"+seed.resistance()));
            if(seed.card().group.equals("generic"))out.accept(Component.literal(String.join(", ",seed.card().traits)));
        }
    }
}
