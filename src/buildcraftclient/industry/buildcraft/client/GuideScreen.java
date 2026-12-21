package industry.buildcraft.client;


import industry.buildcraft.*;
import java.util.*;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import static industry.buildcraft.client.GuideIndex.*;
import static industry.buildcraft.client.GuideLayout.*;

/** A searchable two-page book. Recipes are resolved against the connected world, never a bundled item list. */
public final class GuideScreen extends Screen {
    private static final List<RecipeDisplay> entries=new ArrayList<>();
    private static GuideIndex cached;
    private static net.minecraft.locale.Language language;
    private static void invalidate(){
        entries.clear();cached=null;language=null;
    }
    private static final String TEX="lib/gui/guide/";
    private static final int PAPER=0xfffff8dd,INK=0xff4a3524,RUST=0xff873f24,BLUE=0xff285177,OVER=0x44c99936;
    private static boolean lore,alphabetical,detail,configured;
    private record Region(int x,int y,int w,int h,Runnable choose,Runnable reverse){
        boolean over(double a,double b){return a>=x&&a<x+w&&b>=y&&b<y+h;}
    }
    private record Place(Article a,int page){}
    private final List<Region> regions=new ArrayList<>();
    private final Deque<Place> history=new ArrayDeque<>();
    private final GuideIndex index;
    private Article article;
    private List<Article> results;
    private GuideLayout layout;
    private float scale=1;
    private int left,top,ticks,opening=-1,spread,chapterScroll,mx,my;
    private String filter="all",query="";
    private boolean search,chapters;
    private GuiGraphicsExtractor g;
    private BCGui canvas;
    public static void register(IEventBus bus){
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            (net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut e)->invalidate());
        bus.addListener((RegisterClientPayloadHandlersEvent e)->{
            e.register(Manual.Pages.ID,(m,c)->{
                if(m.first())invalidate();
                entries.addAll(m.entries());
            });
            e.register(Manual.Open.ID,(m,c)->{
                Minecraft mc=Minecraft.getInstance();
                if(mc.level!=null&&mc.player!=null)mc.gui.setScreen(new GuideScreen(m));
            });
        });
    }
    GuideScreen(Manual.Open msg){
        super(Component.translatable("buildcraft.manual.book"));
        if(!configured){detail=ClientOptions.detail.get();configured=true;}
        if(cached==null||language!=net.minecraft.locale.Language.getInstance()){
            cached=new GuideIndex(entries);
            language=net.minecraft.locale.Language.getInstance();
        }
        index=cached;
        results=List.of();refresh();
        Article start=index.find(msg.page());
        if(start==null&&msg.note())start=index.find("mark_info");
        if(start!=null){opening=12;visit(start);}
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){
        scale=Math.min(1f,Math.min((width-4)/410f,(height-4)/248f));
        left=Math.round((width-386*scale)/2);top=Math.round((height-248*scale)/2);
        if(article!=null)layout=new GuideLayout(index,font,article,lore,detail);
    }
    @Override public void tick(){ticks++;if(opening>=0&&opening<12)opening++;}
    public int articleCount(){return (int)index.articles.values().stream().filter(a->!a.category().equals("note")).count();}
    public int itemCount(){return index.catalog.entries().size();}
    public int recipeCount(){return entries.size();}
    public int matches(){return results.size();}
    public int pages(){return article==null?(results.size()+9)/10:layout.pages.size();}
    public String selected(){return article==null?"":article.id();}
    public int tables(){return article==null?0:(int)layout.pages.stream().flatMap(List::stream).filter(x->x.part() instanceof Table).count();}
    private void refresh(){
        var key=query.trim().toLowerCase(Locale.ROOT);
        var order=Comparator.comparing(Article::title,String.CASE_INSENSITIVE_ORDER);
        if(!alphabetical)order=Comparator.<Article>comparingInt(a->categories.indexOf(a.category())).thenComparing(order);
        if(!key.isEmpty())order=Comparator.<Article>comparingInt(a->a.title().equalsIgnoreCase(key)||a.keywords().startsWith(key+"\n")?0:
            a.title().toLowerCase(Locale.ROOT).startsWith(key)||a.keywords().startsWith(key)?1:a.title().toLowerCase(Locale.ROOT).contains(key)?2:3).thenComparing(order);
        var stream=index.articles.values().stream();
        if(filter.equals("catalog")||filter.equals("all")&&!key.isEmpty())
            stream=java.util.stream.Stream.concat(stream,index.catalog.search(key));
        results=stream.filter(a->!a.category().equals("note")&&(filter.equals("all")||filter.equals(a.category())))
            .filter(a->key.isEmpty()||a.keywords().contains(key)).sorted(order).limit(ClientOptions.resultLimit.get()).toList();
        spread=0;
    }
    private void set(Article a,int pg){
        article=a;layout=a==null?null:new GuideLayout(index,font,a,lore,detail);
        chapters=search=false;chapterScroll=0;turn(pg);
    }
    private void visit(Article a){
        if(a==null||a==article)return;
        history.push(new Place(article,spread));set(a,0);
    }
    private void turn(int n){spread=Math.clamp(n,0,Math.max(0,pages()-1))&~1;}
    private void back(){
        if(chapters){chapters=false;return;}
        if(!history.isEmpty()){var prev=history.pop();set(prev.a,prev.page);}
        else if(article!=null)set(null,0);
        else onClose();
    }
    private void category(String key){
        history.clear();query="";filter=key;set(null,0);refresh();
    }
    private boolean over(int x,int y,int w,int h){return mx>=x&&mx<x+w&&my>=y&&my<y+h;}
    private void hot(int x,int y,int w,int h,Runnable pick,String tip){
        hot(x,y,w,h,pick,null,tip);
    }
    private void hot(int x,int y,int w,int h,Runnable pick,Runnable reverse,String tip){
        var region=new Region(x,y,w,h,pick,reverse);regions.add(region);
        if(region.over(mx,my)){
            g.fill(x,y,x+w,y+h,OVER);
            if(tip!=null&&!tip.isEmpty())g.setTooltipForNextFrame(Component.literal(tip),g.mouseX(),g.mouseY());
        }
    }
    private void link(Article a,int x,int y){
        g.item(a.icon(),x,y);
        canvas.fit(a.title(),x+20,y+4,146,BLUE,false);
        hot(x-1,y-1,168,18,()->visit(a),a.category().equals("catalog")?null:a.title());
        if(a.category().equals("catalog")&&over(x-1,y-1,168,18))g.setTooltipForNextFrame(font,a.icon(),g.mouseX(),g.mouseY());
    }
    private void entry(ItemStack s,int x,int y){
        if(s.isEmpty())return;
        g.item(s,x,y);g.itemDecorations(font,s,x,y);
        if(over(x,y,16,16))g.setTooltipForNextFrame(font,s,g.mouseX(),g.mouseY());
        var a=index.find(s);
        if(a!=null&&a!=article)hot(x,y,16,16,()->visit(a),null);
    }
    private void table(Table t,int x,int y){
        Grid grid=t.current();
        String kind=label(t.made?"recipes":"usages")+" · "+label(grid.kind());
        String number=(t.n+1)+"/"+t.choices.size();
        g.fill(x,y,x+166,y+68,0x33704822);
        canvas.fit(kind,x+3,y+2,112,INK,false);canvas.fit(number,x+115,y+2,50,BLUE,true);
        if(t.choices.size()>1)hot(x,y,166,68,()->t.increment(1),()->t.increment(-1),label("change"));
        int sx=x+7,sy=y+13;
        if(grid.kind().equals("craft")||grid.kind().equals("laser")||grid.kind().equals("smith")){
            canvas.blit(TEX+"icons",sx,sy,119,0,54,54);
            int i=0;
            for(var variants:grid.inputs()){
                if(!variants.isEmpty())entry(variants.get((ticks/24)%variants.size()),sx+1+18*(i%grid.width()),sy+1+18*(i/grid.width()));
                i++;
            }
        }else{
            canvas.blit(TEX+"icons",sx+18,sy+18,119,0,18,18);
            var variants=grid.inputs().getFirst();if(!variants.isEmpty())entry(variants.get((ticks/24)%variants.size()),sx+19,sy+19);
        }
        canvas.blit(TEX+"icons",x+82,y+32,180,17,22,17);
        canvas.blit(TEX+"icons",x+121,y+27,209,14,26,26);
        entry(grid.result(),x+126,y+32);
        if(grid.cost()>0&&!ClientOptions.hidePower.get())canvas.fit(Settings.energy(grid.cost()),x+66,y+54,52,RUST,true);
    }
    private void drawPage(int x,int n){
        if(article==null){
            for(int i=0;i<10&&n*10+i<results.size();i++)link(results.get(n*10+i),x,26+19*i);
            if(n==0&&results.isEmpty())canvas.fit(label("empty"),x+2,96,164,INK,true);
        }else if(n<layout.pages.size()){
            for(var spot:layout.pages.get(n)){
                int y=25+spot.y();
                switch(spot.part()){
                    case Label l->g.text(font,l.text(),x,y,l.color(),false);
                    case Illustration pic->{
                        int size=pic.size();
                        if(size==142)g.blit(GuiPipeline.TEXTURED,pic.texture(),x+13,y,0,0,size,size,176,166,256,256);
                        else g.blit(GuiPipeline.TEXTURED,pic.texture(),x+(168-size)/2,y,0,0,size,size,size,size);
                    }
                    case Article a->link(a,x,y);
                    case Table t->table(t,x,y);
                    default->{}
                }
            }
        }
        if(n<pages())canvas.fit((n+1)+" / "+pages(),x+46,220,75,INK,true);
    }
    private void control(String s,int x,int y,int w,Runnable fn,String tip){
        canvas.fit(s,x+1,y+2,w-3,BLUE,true);hot(x,y,w,12,fn,tip);
    }
    private void open(){
        canvas.blit(TEX+"left_page",0,0,0,0,193,248);canvas.blit(TEX+"right_page",193,0,0,0,193,248);
        drawPage(23,spread);drawPage(197,spread+1);
        for(int i=0;i<categories.size();i++){
            int y=14+i*27;
            String category=categories.get(i);
            g.fill(375,y,396,y+25,i==categories.indexOf(filter)&&article==null?0xffccaf68:0xff935438);
            g.fill(375,y+1,395,y+24,0xfffcf0ce);
            g.item(BuildCraft.stack(switch(category){
                case "item"->"wrench";case "block"->"stirling_engine";case "pipe"->"gold_transport_pipe";
                case "action"->"pulsar";case "trigger"->"basic_gate";case "config"->"guide_note";case "catalog"->"list";default->"guide";
            }),377,y+4);
            hot(375,y,21,25,()->category(category),label(category));
        }
        if(spread>0)control("◀",20,218,23,()->turn(spread-2),label("previous"));
        if(spread+2<pages())control("▶",342,218,23,()->turn(spread+2),label("next"));
        if(article==null){
            control(label(filter)+"  ·  "+results.size(),23,10,102,()->category("all"),label("all"));
            control(label(alphabetical?"order":"type"),126,10,65,()->{alphabetical=!alphabetical;refresh();},label(alphabetical?"type":"order"));
            g.fill(198,11,363,23,search?0x4472839f:0x22896143);
            String current=(query.isEmpty()&&!search?label("find"):query)+(search&&ticks%16<8?"_":"");
            canvas.fit(current,202,13,158,INK,false);
            hot(198,10,165,14,()->search=true,()->{query="";refresh();},label("find"));
        }else{
            control("◀ "+label("back"),20,10,48,this::back,label("back"));
            canvas.fit(article.title(),70,12,118,RUST,true);
            if(!layout.chapters.isEmpty())control(label("chapters"),196,10,49,()->chapters=!chapters,label("chapters"));
            control(label(lore?"lore":"plain"),245,10,66,()->{lore=!lore;set(article,0);},label(lore?"plain":"lore"));
            control(label(detail?"detail":"brief"),312,10,55,()->{detail=!detail;set(article,0);},label(detail?"brief":"detail"));
            if(chapters){
                regions.clear();
                int jobs=Math.min(14,layout.chapters.size());
                g.fill(190,22,370,28+13*jobs,RUST);g.fill(191,23,369,27+13*jobs,PAPER);
                var list=layout.chapters.entrySet().stream().skip(chapterScroll).limit(jobs).toList();
                for(int i=0;i<list.size();i++){
                    var row=list.get(i);
                    control(row.getKey(),192,25+13*i,176,()->{turn(row.getValue());chapters=false;},row.getKey());
                }
            }
        }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics){
        super.extractRenderState(graphics);regions.clear();g=graphics;
        g.pose().pushMatrix();g.pose().translate(left,top);g.pose().scale(scale);
        mx=(int)Math.floor((g.mouseX()-left)/scale);my=(int)Math.floor((g.mouseY()-top)/scale);
        canvas=new BCGui(g,0,0);
        if(opening<0){
            canvas.blit(TEX+"cover",92,0,0,0,202,248);
            hot(92,0,202,248,()->opening=0,label("open"));
        }else if(opening<12){
            double angle=(opening-6)*Math.PI/12;
            int leaf=(int)Math.abs(Math.sin(angle)*(opening<6?202:193)),offset=(int)((1-Math.abs(Math.sin(angle)))*35);
            int spine=opening<6?92:(193-leaf)/2+leaf;
            canvas.blit(TEX+"right_page",spine,0,0,0,193,248);
            if(leaf>0)g.blit(GuiPipeline.TEXTURED,BCGui.asset(TEX+(opening<6?"cover":"left_page")),opening<6?spine:spine-leaf,-offset,
                0,0,leaf,248+2*offset,opening<6?202:193,248,256,256);
            g.blit(GuiPipeline.TEXTURED,BCGui.asset(TEX+"cover"),spine-4,-offset,204,0,10,248+2*offset,11,248,256,256);
            hot(0,0,386,248,()->opening=12,"");
        }else open();
        g.pose().popMatrix();g=null;canvas=null;
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        double x=(e.x()-left)/scale,y=(e.y()-top)/scale;
        search=false;
        for(var r:regions.reversed())if(r.over(x,y)){
            if(e.isLeftMouse()){r.choose.run();return true;}
            if(e.isRightMouse()&&r.reverse!=null){r.reverse.run();return true;}
        }
        if(e.isRightMouse()||chapters){back();return true;}
        return super.mouseClicked(e,twice);
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(opening<12)return false;
        int direction=dy<0?1:-1;
        if(chapters)chapterScroll=Math.clamp(chapterScroll+direction,0,Math.max(0,layout.chapters.size()-14));
        else turn(spread+2*direction);
        return true;
    }
    @Override public boolean charTyped(CharacterEvent e){
        if(!search)return super.charTyped(e);
        if(e.isAllowedChatCharacter()&&query.length()<55){query+=e.codepointAsString();refresh();}
        return true;
    }
    @Override public boolean keyPressed(KeyEvent key){
        if(opening<12&&key.isConfirmation()){opening=12;return true;}
        if(search){
            if(key.isEscape())search=false;
            else if(key.isConfirmation()){search=false;if(!results.isEmpty())visit(results.getFirst());}
            else if(key.key()==InputConstants.KEY_BACKSPACE&&!query.isEmpty()){query=query.substring(0,query.offsetByCodePoints(query.length(),-1));refresh();}
            else if(key.isPaste()){
                var text=minecraft.keyboardHandler.getClipboard().replaceAll("\\p{Cntrl}"," ");
                query=font.plainSubstrByWidth(text,290);refresh();
            }
            return true;
        }
        if(key.isEscape()&&chapters){chapters=false;return true;}
        if(key.key()==InputConstants.KEY_BACKSPACE){back();return true;}
        if(key.hasControlDown()&&key.key()==InputConstants.KEY_F){category("all");opening=12;search=true;return true;}
        if(key.isLeft()||minecraft.options.keyLeft.matches(key)||key.key()==InputConstants.KEY_PAGEUP){turn(spread-2);return true;}
        if(key.isRight()||minecraft.options.keyRight.matches(key)||key.key()==InputConstants.KEY_PAGEDOWN){turn(spread+2);return true;}
        return super.keyPressed(key);
    }
}