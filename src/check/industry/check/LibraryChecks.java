package industry.check;

import industry.ic2.*;
import industry.buildcraft.*;
import static industry.check.FactoryChecks.*;
import static industry.ic2.Stacks.*;
import static industry.ic2.IndustrialMachine.*;
import static industry.check.IndustrialChecks.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import static industry.check.BlueprintChecks.*;
import static industry.buildcraft.BlueprintNet.*;
import java.io.IOException;

final class LibraryChecks {
    static void file(GameTestHelper h){
        var w=h.getLevel();var cell=p(h,2,2,2);
        w.setBlockAndUpdate(cell,Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
        var s=card(h,take(h,new Area(cell,cell),false,Direction.WEST));var header=Card.header(s);
        try{
            var data=Plans.export(false,header.key());Plans.storeLocal(header,data,w.registryAccess());
            h.assertTrue(Plans.listLocal().contains(header),"local header and date");
            var bytes=Plans.export(true,header.key());
            h.assertTrue(Arrays.equals(bytes,data)&&Plans.unpack(header.key(),data,w.registryAccess()).occupied(BlockPos.ZERO),"round trip");
            data[data.length-1]^=1;boolean refused=false;
            try{Plans.unpack(header.key(),data,w.registryAccess());}catch(IOException ex){refused=true;}
            h.assertTrue(refused&&Plans.removeLocal(header.key())&&!Plans.listLocal().contains(header)
                &&Plans.load(header.key(),w.registryAccess())!=null,"separate libraries and hash check");
        }catch(IOException ex){h.fail(ex.toString());return;}
        var lib=(Library)bc(h,3,1,2,"library");lib.setItem(0,s);
        h.assertTrue(lib.canPlaceItem(0,s)&&!lib.canPlaceItem(0,bs("blueprint"))&&lib.canPlaceItem(2,bs("template"))&&
            !lib.canPlaceItem(1,s)&&lib.slotLimit(2)==1&&lib.canTakeItemThroughFace(3,s,Direction.UP),"access");
        h.runAfterDelay(25,()->{
            var clone=(Library)restore(h,lib);var d=new Readings(54);clone.readings(d);
            h.assertTrue(d.val(Readings.A)>20&&d.val(Readings.A)<=26&&lib.getItem(1).isEmpty(),"progress and saving "+d.val(Readings.A));
        });
        h.runAfterDelay(54,()->{
            h.assertTrue(lib.getItem(0).isEmpty()&&Card.header(lib.getItem(1)).equals(header),"finished reading");h.succeed();
        });
    }
    private static Snapshot large(Snapshot tiny,net.minecraft.core.HolderGetter.Provider access){
        var v=tiny.write(access);
        int width=65,height=42,depth=49;
        int all=width*height*depth;
        v.store("End",BlockPos.CODEC,new BlockPos(width-1,height-1,depth-1));
        var pages=new net.minecraft.nbt.ListTag();
        for(int start=0;start<all;start+=4096){
            int size=Math.min(all-start,4096);
            var bits=new net.minecraft.util.SimpleBitStorage(2,size);
            for(int i=0;i<size;i++){
                int packed=start+i;
                int x=packed%width,y=(packed/width)%height,z=packed/(width*height);
                bits.set(i,y==height-1||x%8==0&&z%8==0?2:1);
            }
            var page=new net.minecraft.nbt.CompoundTag();
            page.putInt("At",start/4096);page.putLongArray("Codes",bits.getRaw());pages.add(page);
        }
        v.put("Pages",pages);
        return Snapshot.read(v,access);
    }
    static void surfaces(GameTestHelper h){
        var w=h.getLevel();var cell=p(h,2,2,2);
        w.setBlockAndUpdate(cell,Blocks.BRICKS.defaultBlockState());
        w.setBlockAndUpdate(cell.east(),Blocks.DEEPSLATE_TILES.defaultBlockState());
        int[] totals={0,0};
        var shape=large(take(h,new Area(cell,cell.east()),false,Direction.WEST),w.registryAccess());
        var seen=new BitSet();
        shape.surfaces((n,st,mask)->{
            var at=shape.position(n);
            int x=at.getX(),y=at.getY(),z=at.getZ(),expected=0;
            for(var side:Direction.values())if(!shape.local.contains(at.relative(side)))expected|=1<<side.ordinal();
            if(mask==0||mask!=expected||seen.get(n)||!st.is(y==41||x%8==0&&z%8==0?Blocks.DEEPSLATE_TILES:Blocks.BRICKS))
                h.fail("incomplete hull at "+at+" mask="+mask+" expected="+expected);
            seen.set(n);
            totals[0]++;totals[1]+=Integer.bitCount(mask);
        });
        h.assertTrue(totals[0]==65*42*49-63*40*47&&totals[1]==2*(65*42+65*49+42*49),"all occupied pages "+Arrays.toString(totals));
        h.succeed();
    }
    static void parts(GameTestHelper h){
        var rng=new Random(87363714);
        var parts=new Parts();
        try{
            for(int length:new int[]{1,4095,4096,4097,8200,234115}){
                byte[] data=new byte[length];rng.nextBytes(data);byte[] copy=null;
                for(int i=0;i*CHUNK<length;i++)copy=parts.join(i,length,part(data,i));
                h.assertTrue(Arrays.equals(data,copy)&&parts.size()==0,"round trip "+length);
            }
            int refused=0;
            try{parts.join(0,Plans.TRANSFER_LIMIT+1,new byte[CHUNK]);}catch(IOException ex){refused++;}
            try{parts.join(1,8192,new byte[CHUNK]);}catch(IOException ex){refused++;}
            try{parts.join(0,8192,new byte[1]);}catch(IOException ex){refused++;}
            try{parts.join(0,8192,new byte[CHUNK]);parts.join(1,8193,new byte[CHUNK]);}catch(IOException ex){refused++;}
            h.assertTrue(refused==4&&parts.size()==0,"out-of-order, oversize, partial and changed length");
            h.succeed();
        }catch(IOException ex){h.fail(ex.toString());}
    }
}
