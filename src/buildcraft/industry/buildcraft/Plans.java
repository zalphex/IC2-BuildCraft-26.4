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


import java.io.*;
import java.nio.file.*;
import java.security.*;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtAccounter;
import net.neoforged.fml.loading.FMLPaths;

/** Snapshots are shared by the worlds in one instance. A physical client has a separate library.
 * Only lowercase content hashes are used in file names. Display names may contain any language. */
public final class Plans {
    private static final System.Logger LOG=System.getLogger("buildcraft/snapshots");
    public static final int TRANSFER_LIMIT=16*1024*1024;
    private static final long FILE_LIMIT=256L*1024*1024;
    private Plans(){}
    public static boolean valid(String key){
        if(key==null||key.length()!=64)return false;
        for(int i=0;i<64;i++){char c=key.charAt(i);if(!(c>='0'&&c<='9'||c>='a'&&c<='f'))return false;}
        return true;
    }
    private static Path directory(boolean client){return FMLPaths.GAMEDIR.get().resolve(client?"snapshots-client":"snapshots-server");}
    private static Path file(boolean client,String key,String suffix){
        if(!valid(key))throw new IllegalArgumentException("Invalid snapshot key");
        return directory(client).resolve(key+suffix);
    }
    public static String hash(byte[] bytes){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    private static byte[] encode(CompoundTag tag)throws IOException{
        var out=new ByteArrayOutputStream();NbtIo.writeCompressed(tag,out);
        return out.toByteArray();
    }
    private static CompoundTag decode(byte[] bytes,long limit)throws IOException{
        return NbtIo.readCompressed(new ByteArrayInputStream(bytes),NbtAccounter.create(limit));
    }
    private static void write(Path file,byte[] content)throws IOException{
        var dir=file.getParent();
        Files.createDirectories(dir);
        var tmp=Files.createTempFile(dir,"blueprint-",".part");
        try{
            Files.write(tmp,content);
            try{Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException unsupported){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
    public static String save(Snapshot plan,HolderGetter.Provider access){
        try{
            byte[] data=encode(plan.write(access));
            String key=hash(data);
            var path=file(false,key,".bcnbt");
            if(!Files.isRegularFile(path)||Files.size(path)!=data.length||!key.equals(hash(Files.readAllBytes(path))))write(path,data);
            return key;
        }catch(IOException|RuntimeException e){LOG.log(System.Logger.Level.ERROR,"Could not save snapshot",e);return "";}
    }
    private static byte[] bytes(boolean local,String key,long limit)throws IOException{
        var path=file(local,key,".bcnbt");
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)>limit)throw new IOException("Missing or oversized snapshot");
        byte[] data=Files.readAllBytes(path);
        if(data.length>limit||!hash(data).equals(key))throw new IOException("Snapshot checksum mismatch");
        return data;
    }
    public static Snapshot load(String key,HolderGetter.Provider access){
        if(!valid(key))return null;
        try{return Snapshot.read(decode(bytes(false,key,FILE_LIMIT),FILE_LIMIT),access);}
        catch(IOException|RuntimeException e){LOG.log(System.Logger.Level.WARNING,"Could not load snapshot "+key,e);return null;}
    }
    public static byte[] export(boolean local,String key)throws IOException{return bytes(local,key,TRANSFER_LIMIT);}
    public static Snapshot unpack(String key,byte[] data,HolderGetter.Provider access)throws IOException{
        if(!valid(key)||data.length>TRANSFER_LIMIT||!hash(data).equals(key))throw new IOException("Invalid snapshot transfer");
        try{return Snapshot.read(decode(data,64L*1024*1024),access);}
        catch(RuntimeException e){throw new IOException("Unreadable snapshot",e);}
    }
    public static void storeLocal(Card.Header header,byte[] bytes,HolderGetter.Provider access)throws IOException{
        String key=header.key();var snapshot=unpack(key,bytes,access);
        if(header.template()!=snapshot.template)throw new IOException("Wrong snapshot type");
        write(file(true,key,".bcnbt"),bytes);
        write(file(true,key,".header"),encode(header.tag()));
    }
    public static List<Card.Header> listLocal(){
        var dir=directory(true);if(!Files.isDirectory(dir))return List.of();
        var result=new ArrayList<Card.Header>();
        try(var stream=Files.newDirectoryStream(dir,"*.header")){
            for(var path:stream){
                String file=path.getFileName().toString();
                if(file.length()!=71)continue;
                String key=file.substring(0,64);
                if(!valid(key)||!Files.isRegularFile(file(true,key,".bcnbt"),LinkOption.NOFOLLOW_LINKS))continue;
                try{
                    var header=Card.Header.read(NbtIo.readCompressed(path,NbtAccounter.create(64*1024)));
                    if(header!=null&&key.equals(header.key()))result.add(header);
                }catch(IOException|RuntimeException ignored){}
            }
        }catch(IOException e){LOG.log(System.Logger.Level.WARNING,"Cannot list local BuildCraft library",e);}
        result.sort(Comparator.comparingLong(Card.Header::date).reversed().thenComparing(Card.Header::key));return result;
    }
    public static boolean removeLocal(String key){
        if(!valid(key))return false;
        try{
            var header=file(true,key,".header");if(!Files.isRegularFile(header,LinkOption.NOFOLLOW_LINKS))return false;
            Files.deleteIfExists(file(true,key,".bcnbt"));Files.deleteIfExists(header);return true;
        }catch(IOException e){return false;}
    }
}
