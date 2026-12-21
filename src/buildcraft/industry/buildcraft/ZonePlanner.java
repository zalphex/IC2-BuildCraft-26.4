package industry.buildcraft;

import industry.ic2.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import static industry.buildcraft.BuildCraft.*;


import static industry.ic2.Readings.*;

public final class ZonePlanner extends Station {
    private static final int[] NONE={};
    private final Zone[] layers=new Zone[16];
    private int load,save,revision;
    // A complete map must fit on a single map-location item, even if it is copied.
    private final int[] modified=new int[16];
    int modified(int layer){return modified[layer];}
    static final int MAX_CHUNKS=24000;
    ZonePlanner(BlockPos p,BlockState s){super(p,s,22);Arrays.setAll(layers,i->new Zone());}
    public Zone layer(int color){return layers[color];}
    public int revision(){return revision;}
    private int held(){int n=0;for(var z:layers)n+=z.chunks();return n;}
    public boolean paint(int layer,int x0,int z0,int x1,int z1,boolean add){
        if(layer<0||layer>=16||Math.abs((long)x0-x1)>512||Math.abs((long)z0-z1)>512)return false;
        int available=MAX_CHUNKS-held()+layers[layer].chunks();
        int state=layers[layer].paint(x0,z0,x1,z1,add,available);
        if(state==1){modified[layer]=++revision;changed();}
        return state>=0;
    }
    public static boolean encoded(ItemStack s){
        return s.is(item("map_location"))&&SurveyTool.kind(s).equals("zone")&&Stacks.data(s).contains("Zone");
    }
    public static Zone zone(ItemStack s){
        if(!encoded(s))return null;
        long[] data=Stacks.data(s).getLongArray("Zone").orElse(null);
        return data==null||data.length%5!=0||data.length>5*MAX_CHUNKS?null:new Zone(data);
    }
    public static ItemStack card(ItemStack s,Zone zone){
        var copy=s.copyWithCount(1);SurveyTool.clear(copy);
        SurveyTool.mark(copy,"zone",t->{t.putLongArray("Zone",zone.data());t.putString("ZoneName","▦ "+zone.count()+"  ·  "+zone.chunks()+" ☐");});
        return copy;
    }
    @Override public Machine inventoryEndpoint(){return null;}
    @Override public int[] getSlotsForFace(Direction side){return NONE;}
    @Override public int slotLimit(int index){return 1;}
    @Override public boolean canPlaceItem(int slot,ItemStack s){
        return switch(slot){
            case 17->encoded(s);case 20->s.is(item("map_location"));case 18,21->false;
            default->slot>=0&&slot<20&&s.getItem() instanceof Brush;
        };
    }
    @Override public Boolean hasWork(){return load>0||save>0;}
    @Override protected boolean work(ServerLevel w){
        int shade=Brush.shade(getItem(16));boolean busy=false;
        if(shade>=0&&getItem(17).getCount()==1&&encoded(getItem(17))&&getItem(18).isEmpty()){
            if(load<200){++load;active(w);return true;}
            Zone source=zone(getItem(17));
            if(source!=null){
                var shifted=source.shift(-worldPosition.getX(),-worldPosition.getZ());
                if(held()-layers[shade].chunks()+shifted.chunks()<=MAX_CHUNKS){
                    layers[shade]=shifted;modified[shade]=++revision;
                    removeItem(17,1);setItem(18,stack("map_location"));active(w);busy=true;
                }
            }
            load=0;changed();
        }else if(load!=0){load=0;changed();}
        shade=Brush.shade(getItem(19));
        if(shade>=0&&getItem(20).getCount()==1&&getItem(20).is(item("map_location"))&&getItem(21).isEmpty()){
            if(save<200){++save;active(w);return true;}
            var zone=layers[shade].shift(worldPosition.getX(),worldPosition.getZ());
            if(zone.chunks()<=MAX_CHUNKS){
                setItem(21,card(removeItem(20,1),zone));busy=true;active(w);
            }
            save=0;changed();
        }else if(save!=0){save=0;changed();}
        return busy;
    }
    @Override public void readings(Readings d){
        super.readings(d);d.put(A,load);d.put(B,save);d.put(C,revision);
        for(int i=0;i<16;i++)d.put(DETAIL+i,layers[i].count());
    }
    private CompoundTag layers(){
        var v=new CompoundTag();for(int i=0;i<16;i++)if(!layers[i].empty())v.putLongArray("Layer"+i,layers[i].data());
        return v;
    }
    private void read(ValueInput in){
        var v=in.read("Zones",CompoundTag.CODEC).orElseGet(CompoundTag::new);
        for(int i=0;i<16;i++){
            long[] data=v.getLongArray("Layer"+i).orElse(null);
            layers[i]=data!=null&&data.length%5==0?new Zone(data):new Zone();
        }
        revision=in.getIntOr("Revision",0);
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);read(in);
        load=Math.clamp(in.getIntOr("Load",0),0,200);save=Math.clamp(in.getIntOr("Save",0),0,200);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);out.store("Zones",CompoundTag.CODEC,layers());out.putInt("Revision",revision);
        out.putInt("Load",load);out.putInt("Save",save);
    }
    // The block renderer shows a local relief, never the owner's zone data.
    // ZoneMap serves only the viewport of an actively authorised viewer.
    @Override public void handleUpdateTag(ValueInput in){revision=in.getIntOr("Revision",0);}
    @Override protected void writeDisplay(CompoundTag v,HolderGetter.Provider registries){
        v.putInt("Revision",revision);
    }
}
