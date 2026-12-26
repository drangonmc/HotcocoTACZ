package cn.hotcoco.tacz;

import com.google.gson.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import org.slf4j.LoggerFactory;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Optional read-only link to the player's own artwork, motion and sounds.
 * Never extracts an archive, executes scripts, or sends assets over the network.
 */
public final class LocalPack implements PackResources {
    private static final String NS = "hotcocotacz";
    private static final String ROOT = "assets/tacz/";
    private static final Gson JSON = new Gson();
    private final Map<Identifier, IoSupplier<InputStream>> files = new HashMap<>();
    private final ZipFile zip;
    private final String root;

    public static List<PackResources> overlay(List<PackResources> packs) {
        Path path = FabricLoader.getInstance().getConfigDir().resolve(NS).resolve("local.zip");
        PackModel.replace(Map.of());
        if (!Files.isRegularFile(path)) return packs;
        var logger = LoggerFactory.getLogger(NS);
        try {
            var pack = new LocalPack(path);
            var result = new ArrayList<>(packs);
            result.add(pack);
            logger.info("Local pack: {} virtual resources", pack.files.size());
            return result;
        } catch (IOException | RuntimeException bad) {
            logger.warn("Cannot open local.zip, using built-in visuals: {}", bad.getMessage());
            return packs;
        }
    }

    private LocalPack(Path path) throws IOException {
        zip = new ZipFile(path.toFile());
        root = zip.stream().anyMatch(e -> e.getName().startsWith(ROOT + "display/")) ? ROOT
                : ROOT + "custom/tacz_default_gun/" + ROOT;
        try {
            var index = builtin("/visual-index.json");
            var sounds = new JsonObject();
            var models = new HashMap<String,PackModel>();
            for (String type : List.of("guns", "ammo", "parts")) {
                String folder = type.equals("parts") ? "attachments" : type;
                for (var value : index.getAsJsonArray(type)) {
                    String name = value.getAsString();
                    int split=name.indexOf("__");
                    String namespace=split<0?"tacz":name.substring(0,split);
                    String local=split<0?name:name.substring(split+2);
                    String prefix=split<0?root:"assets/"+namespace+"/";
                    var display = zip.getEntry(prefix+"display/"+folder+"/"+local+"_display.json");
                    if (display == null || display.getSize() < 0 || display.getSize() > 131072) continue;
                    try (var in = zip.getInputStream(display)) {
                        var data = JsonParser.parseReader(new InputStreamReader(in,UTF_8)).getAsJsonObject();
                        if (folder.equals("guns")) {
                            try {
                                String geometry=resource(data,"model",namespace);
                                String texture=resource(data,"texture",namespace);
                                String animation=resource(data,"animation",namespace);
                                if (geometry!=null && texture!=null) {
                                    String dest="textures/effect/local_"+name+".png";
                                    var geo=object(prefix+"geo_models/"+geometry+".json");
                                    if (geo!=null && alias(dest,prefix+"textures/"+texture+".png")) {
                                        var motion=animation==null?null:object(prefix+"animations/"+animation+".animation.json");
                                        models.put(name,new PackModel(RangeClient.id(dest),geo,motion,data));
                                    }
                                }
                            } catch (RuntimeException invalid) {
                                LoggerFactory.getLogger(NS).warn("Model {} not supported, using built-in geometry",name);
                            }
                        }
                        String sprite = resource(data, "slot",namespace);
                        if (sprite != null && alias("textures/item/local/"+name+".png",prefix+"textures/"+sprite+".png")) {
                            String base = NS + ":item/local/" + name;
                            put("models/item/local/"+name+".json",Map.of("parent","minecraft:item/generated",
                                    "textures",Map.of("layer0",base)));
                            var fallback = builtin("/assets/" + NS + "/items/" + name + ".json").get("model");
                            var icon = Map.of("type","minecraft:model","model",base);
                            var select = Map.of("type","minecraft:select","property","minecraft:display_context",
                                    "cases",List.of(Map.of("when","gui","model",icon)),"fallback",fallback);
                            put("items/"+name+".json",Map.of("model",select,"hand_animation_on_swap",false));
                        }
                        if (folder.equals("guns") && data.has("sounds")) {
                            var audio = data.getAsJsonObject("sounds");
                            for (String event : List.of("fire","quiet")) {
                                String sound = resource(audio,event.equals("fire") ? "shoot" : "silence",namespace);
                                String key = "local/"+event+"/"+name;
                                if (sound != null && alias("sounds/"+key+".ogg",prefix+"tacz_sounds/"+sound+".ogg")) {
                                    sounds.add(event+"."+name,JSON.toJsonTree(Map.of("replace",true,"sounds",List.of(NS+":"+key))));
                                }
                            }
                        }
                    } catch (JsonParseException | IllegalStateException ignored) {
                        // A missing or malformed entry falls back to the built-in model.
                    }
                }
            }
            if (!sounds.isEmpty()) put("sounds.json",sounds);
            PackModel.replace(models);
            LoggerFactory.getLogger(NS).info("Local rigs: {}",models.size());
        } catch (Exception e) {
            zip.close();
            throw e;
        }
    }

    private JsonObject object(String name) throws IOException {
        var entry=zip.getEntry(name);
        if(entry==null || entry.getSize()<=0 || entry.getSize()>2_097_152) return null;
        try(var stream=zip.getInputStream(entry)) {
            return JsonParser.parseReader(new InputStreamReader(stream,UTF_8)).getAsJsonObject();
        }
    }

    private String resource(JsonObject fields, String key,String ns) {
        if (!fields.has(key) || !fields.get(key).isJsonPrimitive()) return null;
        String id = fields.get(key).getAsString();
        if (!id.startsWith(ns+":")) return null;
        String relative=id.substring(ns.length()+1);
        return relative.matches("[a-z0-9_/-]{1,144}") ? relative : null;
    }

    private JsonObject builtin(String path) throws IOException {
        try (var stream = Objects.requireNonNull(LocalPack.class.getResourceAsStream(path))) {
            return JsonParser.parseReader(new InputStreamReader(stream,UTF_8)).getAsJsonObject();
        }
    }

    private boolean alias(String dest, String source) {
        var file = zip.getEntry(source);
        if (file == null || file.getSize() < 1 || file.getSize() > 4194304) return false;
        files.put(RangeClient.id(dest), () -> zip.getInputStream(file));
        return true;
    }

    private void put(String path, Object value) {
        byte[] bytes = JSON.toJson(value).getBytes(UTF_8);
        files.put(RangeClient.id(path), () -> new ByteArrayInputStream(bytes));
    }

    @Override public PackLocationInfo location() {
        return new PackLocationInfo(NS+"_local", Component.literal("HotcocoTACZ Local"), PackSource.DEFAULT, Optional.empty());
    }
    @Override public IoSupplier<InputStream> getRootResource(String... path) { return null; }
    @Override public <T> T getMetadataSection(MetadataSectionType<T> type) { return null; }
    @Override public IoSupplier<InputStream> getResource(PackType type, Identifier id) {
        return type == PackType.CLIENT_RESOURCES ? files.get(id) : null;
    }
    @Override public Set<String> getNamespaces(PackType type) {
        return type == PackType.CLIENT_RESOURCES ? Set.of(NS) : Set.of();
    }
    @Override public void listResources(PackType type, String namespace, String path, ResourceOutput out) {
        if (type != PackType.CLIENT_RESOURCES || !NS.equals(namespace)) return;
        files.forEach((name, supplier) -> {
            if (path.isEmpty() || name.getPath().startsWith(path+"/")) out.accept(name,supplier);
        });
    }
    @Override public void close() {
        try { zip.close(); } catch (IOException e) { LoggerFactory.getLogger(NS).warn("local.zip close failed",e); }
    }
}
