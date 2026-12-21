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


import net.minecraft.nbt.ListTag;
import net.minecraft.util.SimpleBitStorage;

/** BuildCraft local indexing is x, then y, then z. A scan runs in XZY order.
 * Empty pages are implicit. Templates use a single bit, blueprints use a local palette. */
public final class Snapshot {
    private static final int PAGE=4096;
    public final boolean template;
    public final Area local;
    public final BlockPos offset;
    public final Direction facing;
    private final List<Stamp> palette;
    private final Map<Integer,SimpleBitStorage> pages;
    private final List<Fixture> fixtures;
    private Snapshot(boolean template,Area local,BlockPos offset,Direction facing,List<Stamp> palette,
                     Map<Integer,SimpleBitStorage> pages,List<Fixture> fixtures){
        this.template=template;this.local=local;this.offset=offset;this.facing=facing;
        this.palette=List.copyOf(palette);this.pages=pages;this.fixtures=List.copyOf(fixtures);
    }
    public int count(){return (int)local.volume();}
    public int variants(){return palette.size();}
    public List<Fixture> fixtures(){return fixtures;}
    int index(BlockPos p){
        if(!local.contains(p))return 0;
        int n=(p.getZ()*local.height()+p.getY())*local.width()+p.getX();
        var page=pages.get(n/PAGE);return page==null?0:page.get(n%PAGE);
    }
    @FunctionalInterface public interface Surface {
        /** Packed in the order of the plan's pages, with one bit per exposed face. */
        void visit(int index,BlockState state,int faces);
    }
    private int neighbor(SimpleBitStorage page,int base,int i){
        if(i>=0&&i<page.getSize())return page.get(i);
        int n=base+i;
        var other=pages.get(n/PAGE);
        return other==null?0:other.get(n%PAGE);
    }
    /** Skip empty pages. The innermost loop allocates no BlockPos for enclosed or adjacent cells. */
    public void surfaces(Surface visitor){
        int width=local.width(),height=local.height(),depth=local.depth(),plane=width*height;
        int[] steps={-width,width,-plane,plane,-1,1};
        var glass=Blocks.STAINED_GLASS.pick(DyeColor.LIGHT_BLUE).defaultBlockState();
        for(var e:pages.entrySet()){
            int base=e.getKey()*PAGE;var page=e.getValue();
            for(int i=0;i<page.getSize();i++){
                int k=page.get(i);if(k==0)continue;
                var state=template?glass:palette.get(k).state();
                if(state.isAir())continue;
                int n=base+i,rest=n/width,x=n%width,y=rest%height,z=rest/height;
                int mask=(y==0?1:0)|(y+1==height?2:0)|(z==0?4:0)|(z+1==depth?8:0)|(x==0?16:0)|(x+1==width?32:0);
                for(int face=0;face<6;face++){
                    if((mask&1<<face)!=0)continue;
                    int adjacent=neighbor(page,base,i+steps[face]);
                    if(adjacent!=0){
                        if(template)continue;
                        var other=palette.get(adjacent).state();
                        if(other.isSolidRender()||state.skipRendering(other,Duct.ALL[face]))continue;
                    }
                    mask|=1<<face;
                }
                if(mask!=0||!template&&!state.isSolidRender())visitor.visit(n,state,mask);
            }
        }
    }
    public BlockPos position(int n){
        int width=local.width(),height=local.height(),rest=n/width;
        return new BlockPos(n%width,rest%height,rest/height);
    }
    public void visible(java.util.function.BiConsumer<BlockPos,BlockState> visitor){
        surfaces((n,s,mask)->visitor.accept(position(n),s));
    }
    public Stamp at(BlockPos p){return template?Stamp.AIR:palette.get(index(p));}
    public boolean occupied(BlockPos p){return template?index(p)>0:!at(p).air();}
    public Snapshot replace(Stamp from,Stamp to){
        if(template||from.air()||to.air()||from.equals(to))return this;
        var entries=new ArrayList<>(palette);if(!Collections.replaceAll(entries,from,to))return this;
        return new Snapshot(false,local,offset,facing,entries,pages,fixtures);
    }
    private static int bits(int size){return Math.max(1,32-Integer.numberOfLeadingZeros(size-1));}
    public CompoundTag write(HolderGetter.Provider access){
        var v=new CompoundTag();v.putInt("Format",1);
        v.putBoolean("Template",template);v.putInt("Facing",facing.ordinal());
        v.store("End",BlockPos.CODEC,local.max());v.store("Offset",BlockPos.CODEC,offset);
        var entries=new ListTag();var bodies=new ListTag();var cells=new ListTag();
        for(var stamp:palette)entries.add(stamp.write());
        for(var f:fixtures)bodies.add(f.write(access));
        pages.forEach((start,values)->{
            var node=new CompoundTag();node.putInt("At",start);node.putLongArray("Codes",values.getRaw().clone());cells.add(node);
        });
        v.put("Palette",entries);v.put("Fixtures",bodies);v.put("Pages",cells);return v;
    }
    public static Snapshot read(CompoundTag v,HolderGetter.Provider access){
        if(v.getIntOr("Format",-1)!=1)throw new IllegalArgumentException("Invalid snapshot format");
        boolean template=v.getBooleanOr("Template",false);
        var local=new Area(BlockPos.ZERO,v.read("End",BlockPos.CODEC).orElseThrow());
        var offset=v.read("Offset",BlockPos.CODEC).orElseThrow();
        int side=v.getIntOr("Facing",-1);
        if(!Construction.valid(local)||offset.distSqr(BlockPos.ZERO)>2147483648d||side<2||side>5)
            throw new IllegalArgumentException("Invalid snapshot bounds");
        var palette=new ArrayList<Stamp>();
        var entities=new ArrayList<Fixture>();
        var entries=v.getListOrEmpty("Palette");var bodies=v.getListOrEmpty("Fixtures");
        var cells=v.getListOrEmpty("Pages");
        if(entries.size()<1||entries.size()>local.volume()+1||template&&(entries.size()!=1||!bodies.isEmpty())
            ||bodies.size()>65536||cells.size()>(local.volume()+PAGE-1)/PAGE)throw new IllegalArgumentException("Invalid snapshot counts");
        for(int i=0;i<entries.size();i++)palette.add(Stamp.read(entries.getCompoundOrEmpty(i),access));
        if(!palette.get(0).air())throw new IllegalArgumentException("Expected air in palette slot zero");
        for(int i=0;i<bodies.size();i++)entities.add(Fixture.read(bodies.getCompoundOrEmpty(i),access,local));
        var pages=new TreeMap<Integer,SimpleBitStorage>();
        int limit=template?2:palette.size();
        for(int i=0;i<cells.size();i++){
            var n=cells.getCompoundOrEmpty(i);int start=n.getIntOr("At",-1);
            if(start<0||start*4096L>=local.volume()||pages.containsKey(start))throw new IllegalArgumentException("Invalid page address");
            int size=(int)Math.min(PAGE,local.volume()-start*4096L);
            var page=new SimpleBitStorage(bits(limit),size,n.getLongArray("Codes").orElseThrow().clone());
            page.getAll(k->{if(k<0||k>=limit)throw new IllegalArgumentException("Invalid palette index");});
            pages.put(start,page);
        }
        return new Snapshot(template,local,offset,Duct.ALL[side],palette,pages,entities);
    }
    public final class Plan {
        public final Rotation rotation;
        private final Rotation inverse;
        public final BlockPos origin;
        public final Area bounds;
        public final List<Fixture> fixtures;
        private final List<Stamp> rotated;
        private Plan(HolderGetter.Provider access,BlockPos base,Direction direction){
            rotation=Arrays.stream(Rotation.values()).filter(r->r.rotate(facing)==direction).findFirst().orElse(Rotation.NONE);
            inverse=Arrays.stream(Rotation.values()).filter(r->r.getRotated(rotation)==Rotation.NONE).findFirst().orElseThrow();
            origin=base.offset(offset.rotate(rotation));
            bounds=Area.of(origin,origin.offset(local.max().rotate(rotation)));
            rotated=palette.stream().map(s->s.rotate(rotation,access)).toList();
            fixtures=Snapshot.this.fixtures.stream().map(f->f.rotate(rotation)).toList();
        }
        public int indexAt(BlockPos p){return index(p.subtract(origin).rotate(inverse));}
        public Stamp stamp(BlockPos p){return template?Stamp.AIR:rotated.get(indexAt(p));}
        public boolean wanted(BlockPos p){return template?indexAt(p)!=0:!stamp(p).air();}
        public boolean template(){return template;}
    }
    public Plan plan(HolderGetter.Provider access,BlockPos base,Direction facing){return new Plan(access,base,facing);}

    /** Mutable state belongs exclusively to an architect table. It is checkpointed with its cursor. */
    public static final class Scan {
        public final Area box;
        public final boolean template;
        private final BlockPos offset;
        private final Direction facing;
        private final Map<Stamp,Integer> reverse=new LinkedHashMap<>();
        private final Map<Integer,int[]> pages=new TreeMap<>();
        private final Map<BlockState,Integer> common=new IdentityHashMap<>();
        private int cursor;
        public Scan(Area box,boolean template,BlockPos base,Direction facing){
            if(!Construction.valid(box)||facing.getAxis().isVertical())throw new IllegalArgumentException("Invalid scan");
            this.box=box;this.template=template;this.facing=facing;this.offset=box.min().subtract(base);
            reverse.put(Stamp.AIR,0);
        }
        public int cursor(){return cursor;}
        public boolean finished(){return cursor>=box.volume();}
        public int rate(){return template?900:300;}
        public static BlockPos point(Area box,int n){
            int row=n/box.width(),layer=row/box.depth();
            int x=n%box.width(),z=row%box.depth();
            return box.min().offset((row&1)==0?x:box.width()-1-x,layer,(layer&1)==0?z:box.depth()-1-z);
        }
        private int code(ServerLevel w,BlockPos p,BlockState s){
            if(s.isAir())return 0;
            if(template)return 1;
            if(!s.hasBlockEntity()){
                var old=common.get(s);if(old!=null)return old;
            }
            var stamp=Stamp.capture(w,p);
            int i=reverse.computeIfAbsent(stamp,ignored->reverse.size());
            if(!s.hasBlockEntity())common.put(s,i);return i;
        }
        public int next(ServerLevel w){return next(w,p->true);}
        public int next(ServerLevel w,java.util.function.Predicate<BlockPos> ready){
            int start=cursor;
            long last=Long.MIN_VALUE;
            for(int i=0;i<rate()&&!finished();i++){
                var p=point(box,cursor);
                long chunk=ChunkPos.pack(p);
                if(last!=chunk&&!ready.test(p)){
                    // Pipeline up to three upcoming columns while the first one becomes entity-ticking.
                    int next=cursor,budget=3;
                    while(++next<box.volume()&&next<cursor+64&&budget>0){
                        var upcoming=point(box,next);
                        if(ChunkPos.pack(upcoming)!=chunk){
                            ready.test(upcoming);chunk=ChunkPos.pack(upcoming);budget--;
                        }
                    }
                    break;
                }
                last=chunk;
                int kind=code(w,p,w.getBlockState(p));
                if(kind!=0){
                    var rel=p.subtract(box.min());int n=(rel.getZ()*box.height()+rel.getY())*box.width()+rel.getX();
                    var page=pages.computeIfAbsent(n/PAGE,j->new int[(int)Math.min(PAGE,box.volume()-PAGE*(long)j)]);
                    page[n%PAGE]=kind;
                }
                cursor++;
            }
            return cursor-start;
        }
        private Snapshot snapshot(List<Fixture> fixtures){
            var packed=new TreeMap<Integer,SimpleBitStorage>();
            int width=bits(template?2:reverse.size());
            pages.forEach((n,values)->packed.put(n,new SimpleBitStorage(width,values.length,values)));
            return new Snapshot(template,new Area(BlockPos.ZERO,box.max().subtract(box.min())),offset,facing,
                List.copyOf(reverse.keySet()),packed,fixtures);
        }
        private int group;
        private final Map<UUID,Fixture> scanned=new LinkedHashMap<>();
        /** Read entities in small groups from loaded chunks, including a painting spanning two groups only once. */
        Snapshot collect(ServerLevel w,java.util.function.Predicate<BlockPos> ready){
            if(!finished())throw new IllegalStateException("Still scanning");
            if(template)return snapshot(List.of());
            for(int i=0;i<12&&group<box.chunkCount();i++){
                var section=box.section(group);
                if(!ready.test(section.min()))return null;
                for(var e:w.getEntities((net.minecraft.world.entity.Entity)null,section.bounds(),Fixture::allowed))
                    scanned.computeIfAbsent(e.getUUID(),id->Fixture.capture(box.min(),e));
                group++;
            }
            return group<box.chunkCount()?null:snapshot(List.copyOf(scanned.values()));
        }
        public Snapshot finish(ServerLevel w){
            if(!finished())throw new IllegalStateException("Still scanning");
            var list=new ArrayList<Fixture>();
            if(!template)for(var e:w.getEntities((net.minecraft.world.entity.Entity)null,box.bounds(),Fixture::allowed)){
                var f=Fixture.capture(box.min(),e);if(f!=null)list.add(f);
            }
            return snapshot(list);
        }
        public CompoundTag save(HolderGetter.Provider access){
            var tag=snapshot(List.of()).write(access);tag.putInt("Next",cursor);return tag;
        }
        public static Scan restore(Area box,CompoundTag v,HolderGetter.Provider access){
            var draft=read(v,access);
            if(!draft.local.max().equals(box.max().subtract(box.min())))throw new IllegalArgumentException("Scan dimensions changed");
            var scan=new Scan(box,draft.template,box.min().subtract(draft.offset),draft.facing);
            for(var stamp:draft.palette)scan.reverse.put(stamp,scan.reverse.size());
            if(scan.reverse.size()!=draft.palette.size())throw new IllegalArgumentException("Ambiguous palette");
            draft.pages.forEach((i,b)->{
                int[] a=new int[b.getSize()];b.unpack(a);scan.pages.put(i,a);
            });
            scan.cursor=Math.clamp(v.getIntOr("Next",0),0,draft.count());return scan;
        }
    }
}
