package industry.ic2;

import java.util.*;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenCustomHashMap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Predict manual transfers from the stacks already visible in this menu.
 * No server inventory or recipe data is copied to the client. A row is just
 * a visible slot index and a bit set of possible destinations. */
public final class SlotHints {
    private static final int MAX=512;
    public record Row(int source,BitSet allowed){}
    public record Update(int window,byte[] limits,List<Row> rows) implements CustomPacketPayload {
        public static final Type<Update> ID=new Type<>(Identifier.parse("ic2:slot_hints"));
        static final StreamCodec<RegistryFriendlyByteBuf,Row> ROW=StreamCodec.composite(
            ByteBufCodecs.VAR_INT,Row::source,ByteBufCodecs.BIT_SET,Row::allowed,Row::new);
        static final StreamCodec<RegistryFriendlyByteBuf,Update> CODEC=StreamCodec.composite(
            ByteBufCodecs.VAR_INT,Update::window,ByteBufCodecs.byteArray(MAX),Update::limits,
            ROW.apply(ByteBufCodecs.list(MAX)),Update::rows,Update::new);
        @Override public Type<Update> type(){return ID;}
    }
    static void register(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1").playToClient(Update.ID,Update.CODEC));
    }
    private final FactoryMenu menu;
    private final int end;
    private final Map<ItemStack,BitSet> byStack=new Object2ObjectOpenCustomHashMap<>(ItemStackLinkedSet.TYPE_AND_TAG);
    private final ItemStack[] seen;
    private int mode=-1,tier=-1,columns=-1;
    private boolean coolant;
    private byte[] limits;
    private List<Row> sent;
    private int refresh;
    SlotHints(FactoryMenu menu){
        this.menu=menu;end=menu.layout.slots().size();
        seen=new ItemStack[menu.slots.size()+1];
        Arrays.fill(seen,ItemStack.EMPTY);
    }
    private ItemStack stack(int index){
        return index==menu.slots.size()?menu.getCarried():menu.getSlot(index).getItem();
    }
    int limit(int slot,int fallback){
        return limits==null?fallback:Byte.toUnsignedInt(limits[slot]);
    }
    boolean accepts(int slot,ItemStack candidate){
        var mask=byStack.get(candidate);
        return mask==null||mask.get(slot);
    }
    void apply(Update update){
        if(update.window!=menu.containerId||update.limits.length!=end)return;
        limits=update.limits;
        byStack.clear();
        for(Row row:update.rows){
            if(row.source<0||row.source>=seen.length)continue;
            var visible=stack(row.source);
            if(!visible.isEmpty())byStack.put(visible.copyWithCount(1),row.allowed);
        }
    }
    /** The server side always calls the actual Slot methods, including custom recipe and owner checks. */
    Update current(boolean force){
        if(end==0||end>MAX||seen.length>MAX)return null;
        var data=menu.data;
        boolean core=menu.key.equals("ic2:nuclear_reactor");
        boolean dirty=force||sent==null||--refresh<=0||mode!=data.val(Readings.MODE)||tier!=data.val(Readings.TIER)
            ||core&&(columns!=data.val(Readings.A)||coolant!=data.flag(Readings.B));
        boolean changed=false;
        for(int i=0;i<seen.length;i++){
            var stack=stack(i);
            if(ItemStack.isSameItemSameComponents(seen[i],stack))continue;
            seen[i]=stack.copyWithCount(1);changed=true;
        }
        if(!dirty&&!changed)return null;
        refresh=20;
        mode=data.val(Readings.MODE);tier=data.val(Readings.TIER);
        columns=data.val(Readings.A);coolant=data.flag(Readings.B);
        var sizes=new byte[end];
        for(int j=0;j<end;j++)sizes[j]=(byte)menu.getSlot(j).getMaxStackSize();
        var rows=new ArrayList<Row>();
        byStack.clear();
        for(int i=0;i<seen.length;i++){
            if(i<end&&menu.layout.slots().get(i).display())continue;
            var item=seen[i];
            if(item.isEmpty()||byStack.containsKey(item))continue;
            var mask=new BitSet(end);
            for(int j=0;j<end;j++){
                var cell=menu.layout.slots().get(j);
                if(!cell.display()&&!cell.kind().equals("armor")&&sizes[j]!=0&&menu.getSlot(j).mayPlace(item))mask.set(j);
            }
            byStack.put(item,mask);rows.add(new Row(i,mask));
        }
        if(!force&&!changed&&rows.equals(sent)&&Arrays.equals(sizes,limits))return null;
        limits=sizes;sent=rows;
        return new Update(menu.containerId,sizes,rows);
    }
    void send(ServerPlayer player,boolean force){
        if(player.connection==null||player.containerMenu!=menu||!player.connection.hasChannel(Update.ID))return;
        var update=current(force);
        if(update!=null)PacketDistributor.sendToPlayer(player,update);
    }
}
