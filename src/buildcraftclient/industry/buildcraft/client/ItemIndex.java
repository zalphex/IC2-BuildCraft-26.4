package industry.buildcraft.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.*;
import industry.buildcraft.BuildCraft;
import java.util.stream.Stream;
import industry.ic2.Stacks;
import static industry.buildcraft.client.GuideIndex.Article;

/** The creative search tab is the 26.4 equivalent of getSubItems(SEARCH). Do not
 * invent pages for hidden objects such as technical blocks or inactive profiles. */
final class ItemIndex {
    private final Map<String,Article> pages=new LinkedHashMap<>();
    private final Map<Item,List<Article>> variants=new IdentityHashMap<>();
    private final Map<String,List<Article>> grouped=new HashMap<>();
    private final List<Article> searchable=new ArrayList<>();
    ItemIndex(Minecraft mc){
        var tab=CreativeModeTabs.searchTab();
        if(tab.getSearchTabDisplayItems().isEmpty())
            CreativeModeTabs.tryRebuildTabContents(mc.level.enabledFeatures(),false,mc.level.registryAccess());
        var context=Item.TooltipContext.of(mc.level,mc.player);
        boolean limit=BuiltInRegistries.ITEM.size()>ClientOptions.itemLimit.get();
        for(var item:tab.getSearchTabDisplayItems()){
            if(item.isEmpty())continue;
            String id=Stacks.id(item);
            if(limit&&!id.startsWith("minecraft:")&&!BuildCraft.owns(item))continue;
            var group=variants.computeIfAbsent(item.getItem(),k->new ArrayList<>());
            String title=item.getHoverName().getString();
            StringBuilder keys=new StringBuilder(title);
            for(var line:item.getTooltipLines(context,mc.player,TooltipFlag.NORMAL)){
                String text=line.getString();
                if(!title.equals(text))keys.append('\n').append(net.minecraft.ChatFormatting.stripFormatting(text));
            }
            keys.append('\n').append(id).append('\n').append(id.substring(id.indexOf(':')+1).replace('_',' '));
            var a=new Article(id+(group.isEmpty()?"":"#"+group.size()),"catalog",title,"",item.copy(),keys.toString().toLowerCase(Locale.ROOT));
            group.add(a);pages.put(a.id(),a);
        }
        for(var group:variants.values()){
            if(group.size()<=200){searchable.addAll(group);continue;}
            var base=group.getFirst();
            String id=base.id()+"#all";
            String title=base.title();
            var a=new Article(id,"catalog",title+" × "+group.size(),"",base.icon(),(title+"\n"+base.id()).toLowerCase(Locale.ROOT));
            pages.put(id,a);grouped.put(id,group);searchable.add(a);
        }
    }
    Stream<Article> search(String key){
        if(key.isEmpty()||grouped.isEmpty())return searchable.stream();
        return searchable.stream().flatMap(a->{
            var group=grouped.get(a.id());
            return group!=null&&!a.keywords().contains(key)?group.stream():Stream.of(a);
        });
    }
    List<Article> entries(){return searchable;}
    List<Article> group(Article article){return grouped.get(article.id());}
    Article get(String id){return pages.get(id);}
    Article get(ItemStack stack){
        var list=variants.get(stack.getItem());
        if(list==null)return null;
        if(list.size()>1)for(var a:list)if(ItemStack.isSameItemSameComponents(a.icon(),stack))return a;
        return list.getFirst();
    }
}
