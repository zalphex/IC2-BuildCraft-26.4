package industry.buildcraft.client;


import industry.buildcraft.BuildCraft;
import java.util.*;
import java.util.regex.*;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.*;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import static industry.buildcraft.client.GuideIndex.*;

/** Tags are presentation data. In particular json_insn examples are always drawn as text. */
final class GuideLayout {
    static final int WIDTH=168,HEIGHT=190;
    private static final Pattern TAG=Pattern.compile("<(/?)([a-z_]+)\\b([^>]*)>");
    private static final Pattern OPTION=Pattern.compile("(\\w+)\\s*=\\s*\"([^\"]*)\"");
    private static final Pattern HEADING=Pattern.compile("(?m)^#{1,4}\\s+([^\\n]+)");
    record Label(FormattedCharSequence text,int color){}
    record Illustration(Identifier texture,int size){}
    record Spot(int y,Object part){}
    static final class Table {
        final boolean made;
        final List<Grid> choices;
        int n;
        Table(boolean made,List<Grid> choices){this.made=made;this.choices=choices;}
        Grid current(){return choices.get(n);}
        void increment(int delta){n=Math.floorMod(n+delta,choices.size());}
    }
    final List<List<Spot>> pages=new ArrayList<>();
    final Map<String,Integer> chapters=new LinkedHashMap<>();
    private final GuideIndex index;
    private final Font font;
    private final Deque<Style> styles=new ArrayDeque<>();
    private MutableComponent paragraph=Component.empty();
    private int y;
    GuideLayout(GuideIndex index,Font font,Article article,boolean lore,boolean detail){
        this.index=index;this.font=font;page();
        styles.push(Style.EMPTY);
        if(article.category().equals("catalog")){
            item(article);
            return;
        }
        String s=article.source()
            .replace("$[special.all_crafting](buildcraftlib:guide)","<recipes_usages stack=\"buildcraftlib:guide\"/>")
            .replace("$[special.new_page]","<new_page/>")
            .replaceAll("(?s)<"+(lore?"no_lore":"lore")+">.*?</"+(lore?"no_lore":"lore")+">","")
            .replaceAll("(?s)<"+(detail?"no_detail":"detail")+">.*?</"+(detail?"no_detail":"detail")+">","")
            .replaceAll("(?s)\\[([^]]+)]\\(https?://[^)]+\\)","$1")
            .replaceAll("(?i)<(?:guide_md|json_insn)>","<italic>")
            .replaceAll("(?i)</(?:guide_md|json_insn)>","</italic>");
        s=HEADING.matcher(s).replaceAll("<chapter name=\"$1\"/>");
        var m=TAG.matcher(s);int last=0;
        while(m.find()){
            text(s.substring(last,m.start()));last=m.end();
            String type=m.group(2);
            boolean end=!m.group(1).isEmpty();
            var options=new HashMap<String,String>();var arg=OPTION.matcher(m.group(3));
            while(arg.find())options.put(arg.group(1),arg.group(2));
            if(type.equals("chapter")){
                flush();String title=options.getOrDefault("name","");
                if(title.startsWith("item.")||title.startsWith("tile."))title=article.title();
                if(y>0)y+=3;
                for(var line:font.split(Component.literal(title).withStyle(ChatFormatting.BOLD),WIDTH)){
                    fit(28);chapters.putIfAbsent(title,pages.size()-1);
                    add(new Label(line,0xff843b1f),11);
                }
            }else if(type.equals("new_page")){
                flush();if(y>0)page();
            }else if(type.equals("recipes")||type.equals("usages")||type.equals("recipes_usages")){
                flush();var target=index.convert(options.getOrDefault("stack",""),options.getOrDefault("data",""));
                for(boolean made:new boolean[]{true,false}){
                    if(made&&type.equals("usages")||!made&&type.equals("recipes"))continue;
                    var grids=index.grids(target,made);if(!grids.isEmpty())add(new Table(made,grids),73);
                }
            }else if(type.equals("image")){
                flush();var path=switch(options.getOrDefault("src","")){
                    case "buildcraftcore:textures/items/marker_path.png"->"item/core/marker_path";
                    case "buildcraftlib:textures/items/guide_book.png"->"item/lib/guide_book";
                    case "buildcraftenergy:textures/gui/combustion_engine_gui.png"->"legacy/energy/gui/combustion_engine_gui";
                    default->"";
                };
                if(!path.isEmpty()){
                    int size=path.startsWith("legacy/")?142:64;
                    add(new Illustration(BuildCraft.key("textures/"+path+".png"),size),size+4);
                }
            }else if(type.equals("link")){
                var id=options.getOrDefault("to","");var a=index.find(id);
                if(a!=null){flush();add(a,19);}else text(id);
            }else if(type.equals("note")){
                flush();
                if(!end&&index.articles.containsKey(options.get("id")))add(index.articles.get(options.get("id")),19);
            }else if(Set.of("bold","italic","underline","blue","red","green","hint").contains(type)){
                if(end){if(styles.size()>1)styles.pop();continue;}
                var style=styles.peek();
                styles.push(switch(type){
                    case "bold"->style.withBold(true);
                    case "italic"->style.withItalic(true);
                    case "underline"->style.withUnderlined(true);
                    case "red"->style.withColor(0x9b2b1b);
                    case "green"->style.withColor(0x316c2c);
                    default->style.withColor(0x204686);
                });
            }
        }
        text(s.substring(last));flush();
        while(pages.size()>1&&pages.getLast().isEmpty())pages.removeLast();
    }
    private void heading(String title){
        fit(28);chapters.putIfAbsent(title,pages.size()-1);
        for(var line:font.split(Component.literal(title).withStyle(ChatFormatting.BOLD),WIDTH))
            add(new Label(line,0xff843b1f),11);
    }
    private void item(Article a){
        heading(a.title());
        var group=index.catalog.group(a);
        if(group!=null){for(var link:group)add(link,19);return;}
        var stack=a.icon();
        var mc=net.minecraft.client.Minecraft.getInstance();
        var context=net.minecraft.world.item.Item.TooltipContext.of(mc.level,mc.player);
        var lines=stack.getTooltipLines(context,mc.player,net.minecraft.world.item.TooltipFlag.NORMAL);
        for(var line:lines.subList(Math.min(lines.size(),1),lines.size()))
            for(var l:font.split(Component.literal(net.minecraft.ChatFormatting.stripFormatting(line.getString())),WIDTH))
                add(new Label(l,0xff3d3024),10);
        String id=industry.ic2.Stacks.id(stack);
        for(var l:font.split(Component.literal(id),WIDTH))add(new Label(l,0xff556c71),10);
        y+=3;
        var subject=index.subject(stack);if(subject!=null)add(subject,19);
        for(boolean made:new boolean[]{true,false}){
            var grids=index.grids(stack,made);
            var exact=grids.stream().filter(grid->made?net.minecraft.world.item.ItemStack.isSameItemSameComponents(grid.result(),stack):
                grid.inputs().stream().flatMap(List::stream).anyMatch(s->net.minecraft.world.item.ItemStack.isSameItemSameComponents(s,stack))).toList();
            var shown=exact.isEmpty()?grids:exact;
            if(!shown.isEmpty()){
                fit(73);chapters.put(label(made?"recipes":"usages"),pages.size()-1);
                add(new Table(made,shown),73);
            }
        }
    }
    private void text(String raw){
        String[] parts=raw.replace("&lt;","<").replace("&gt;",">").replace("&amp;","&").replace("&quot;","\"").split("\\n\\s*\\n",-1);
        for(int i=0;i<parts.length;i++){
            if(i!=0)flush();
            String s=parts[i].replaceAll("\\s+"," ");
            if(paragraph.getSiblings().isEmpty())s=s.stripLeading();
            if(!s.isEmpty())paragraph.append(Component.literal(s).setStyle(styles.peek()));
        }
    }
    private void flush(){
        if(!paragraph.getString().isBlank()){
            for(var line:font.split(paragraph,WIDTH))add(new Label(line,0xff3d3024),10);
            y+=4;
        }
        paragraph=Component.empty();
    }
    private void fit(int h){if(y+h>HEIGHT)page();}
    private void add(Object part,int height){fit(height);pages.getLast().add(new Spot(y,part));y+=height;}
    private void page(){pages.add(new ArrayList<>());y=0;}
}
