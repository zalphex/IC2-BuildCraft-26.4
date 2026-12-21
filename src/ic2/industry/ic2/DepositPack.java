package industry.ic2;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.metadata.pack.PackFormat;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.KnownPack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.util.InclusiveRange;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.resource.EmptyPackResources;

/** Overlay just the non-default features before data loading. There is no write to a world
 * or resource pack, and unconfigured ores keep the vanilla count and height providers. */
final class DepositPack extends EmptyPackResources {
    private static final Component LABEL=Component.literal("IndustrialCraft · Ore settings");
    private static final PackMetadataSection META=new PackMetadataSection(LABEL,new InclusiveRange<>(PackFormat.of(104),PackFormat.of(129)));
    private final Map<Identifier,byte[]> files;
    private DepositPack(PackLocationInfo id,Map<Identifier,byte[]> files){super(id,META);this.files=files;}
    static void packs(AddPackFindersEvent event){
        if(event.getPackType()!=PackType.SERVER_DATA)return;
        var files=new HashMap<Identifier,byte[]>();
        for(var ore:OreSettings.Ore.values()){
            if(!ore.custom())continue;
            String name="ore_"+ore.name;
            var placed=new JsonObject();placed.addProperty("feature","ic2:"+name);
            var steps=new com.google.gson.JsonArray();placed.add("placement",steps);
            for(String key:List.of("ic2:overworld","ic2:deposit","minecraft:biome")){
                var step=new JsonObject();step.addProperty("type",key);
                if(key.equals("ic2:deposit"))step.addProperty("metal",ore.name);
                steps.add(step);
            }
            files.put(Terrain.key("worldgen/placed_feature/"+name+".json"),bytes(placed));
            if(ore.vein.get()==ore.size)continue;
            String path="worldgen/feature/"+name+".json";
            try(var in=new InputStreamReader(Objects.requireNonNull(Industrial.class.getResourceAsStream("/data/ic2/"+path)),StandardCharsets.UTF_8)){
                var json=JsonParser.parseReader(in).getAsJsonObject();json.addProperty("size",ore.vein.get());
                files.put(Terrain.key(path),bytes(json));
            }catch(IOException ex){throw new UncheckedIOException(ex);}
        }
        if(files.isEmpty())return;
        event.addRepositorySource(out->{
            // As in NeoForge's AddPackFindersEvent, provide an identity for a built-in pack.
            // Unlike a static jar resource this pack depends on the local startup config.
            // Use the mod's own namespace and include the data and placement settings so
            // two installations with different values never advertise the same known pack.
            String version=net.neoforged.fml.ModList.get().getModContainerById("ic2").orElseThrow().getModInfo().getVersion().toString();
            var identity=new KnownPack("ic2","configured_ores",version+"-"+fingerprint(files));
            var info=new PackLocationInfo("mod/ic2:configured_ores",LABEL,PackSource.BUILT_IN,Optional.of(identity));
            var supplier=new EmptyPackResources.EmptyResourcesSupplier(META){
                @Override public DepositPack openMetadata(PackLocationInfo location){return new DepositPack(location,files);}
            };
            var pack=Pack.readMetaAndCreate(info,supplier,PackType.SERVER_DATA,new PackSelectionConfig(true,Pack.Position.TOP,false));
            if(pack==null)throw new IllegalStateException("Could not register configured IC2 ores");
            out.accept(pack);
        });
    }
    private static String fingerprint(Map<Identifier,byte[]> files){
        try{
            var digest=java.security.MessageDigest.getInstance("SHA-256");
            new TreeMap<>(files).forEach((id,content)->{
                digest.update(id.toString().getBytes(StandardCharsets.UTF_8));digest.update((byte)0);
                digest.update(content);digest.update((byte)0);
            });
            var values=new StringBuilder().append(OreSettings.normalize.get()).append(':').append(OreSettings.density.get());
            for(var ore:OreSettings.Ore.values())values.append(':').append(ore.name).append(':').append(ore.enabled.get())
                .append(':').append(ore.attempts.get()).append(':').append(ore.vein.get()).append(':').append(ore.from.get())
                .append(':').append(ore.to.get()).append(':').append(ore.distribution.get());
            return HexFormat.of().formatHex(digest.digest(values.toString().getBytes(StandardCharsets.UTF_8)));
        }catch(java.security.NoSuchAlgorithmException ex){throw new AssertionError(ex);}
    }
    private static byte[] bytes(JsonObject json){return json.toString().getBytes(StandardCharsets.UTF_8);}
    @Override public Set<String> getNamespaces(PackType type){return type==PackType.SERVER_DATA?Set.of("ic2"):Set.of();}
    @Override public IoSupplier<InputStream> getResource(PackType type,Identifier location){
        byte[] data=type==PackType.SERVER_DATA?files.get(location):null;
        return data==null?null:()->new ByteArrayInputStream(data);
    }
    @Override public void listResources(PackType type,String namespace,String path,PackResources.ResourceOutput out){
        if(type!=PackType.SERVER_DATA||!"ic2".equals(namespace))return;
        String prefix=path.isEmpty()?"":path.endsWith("/")?path:path+"/";
        files.forEach((name,bytes)->{
            if(name.getPath().startsWith(prefix))out.accept(name,()->new ByteArrayInputStream(bytes));
        });
    }
}
