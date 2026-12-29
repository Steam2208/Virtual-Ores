package local.virtualores;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Set;

/** Installation defaults only. Saved profiles must never consult this file while loading. */
public final class WorldPresets {
    public static final String FILE = "virtualores-defaults.json";
    private static volatile OreProfile current = OreProfile.defaults();
    private WorldPresets() {}

    public static OreProfile defaults() { return current; }

    public static void initialize(Path file) {
        try { current = loadOrCreate(file); }
        catch (IOException | IllegalArgumentException e) {
            throw new IllegalStateException("Cannot load Virtual Ores presets: " + file
                    + ". Fix this file before restarting; it has not been overwritten. " + e.getMessage(), e);
        }
    }

    /** Public for tooling/tests; does not change the installation's active defaults. */
    public static OreProfile loadOrCreate(Path file) throws IOException {
        if (!Files.exists(file)) {
            Path parent = file.toAbsolutePath().getParent();
            Files.createDirectories(parent);
            Path temporary = Files.createTempFile(parent, "virtualores-defaults-", ".tmp");
            try {
                Files.writeString(temporary, encode(OreProfile.defaults()), StandardCharsets.UTF_8);
                try { Files.move(temporary, file.toAbsolutePath()); }
                catch (FileAlreadyExistsException ignored) { /* Never replace an existing config. */ }
            } finally { Files.deleteIfExists(temporary); }
        }
        if (Files.size(file) > 1_048_576) throw new IllegalArgumentException("Config exceeds 1 MiB");
        try (Reader input = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { return decode(input); }
    }

    public static OreProfile decode(String json) throws IOException { return decode(new StringReader(json)); }

    private static OreProfile decode(Reader input) throws IOException {
        JsonReader reader = new JsonReader(input);
        reader.setLenient(false);
        JsonObject root = object(readValue(reader, 0));
        if (reader.peek() != JsonToken.END_DOCUMENT) throw new IllegalArgumentException("Trailing JSON content");
        fields(root, Set.of("format_version", "enabled", "rules"));
        if (integer(root, "format_version") != 1) throw new IllegalArgumentException("Unsupported format_version");
        boolean enabled = bool(root, "enabled");
        JsonElement entries = required(root, "rules");
        if (!entries.isJsonArray()) throw new IllegalArgumentException("rules must be an array");
        if (entries.getAsJsonArray().size() > OreProfile.MAX_RULES) throw new IllegalArgumentException("Maximum 128 rules");
        var rules = new ArrayList<OreKind>();
        int index = 0;
        for (JsonElement entry : entries.getAsJsonArray()) {
            try { rules.add(rule(object(entry))); }
            catch (IllegalArgumentException e) { throw new IllegalArgumentException("rules[" + index + "]: " + e.getMessage(), e); }
            index++;
        }
        return new OreProfile(enabled, rules);
    }

    private static OreKind rule(JsonObject t) {
        fields(t, Set.of("id", "label", "block", "deep_block", "dimension", "host", "active",
                "height_mode", "min_y", "max_y", "min_depth", "max_depth", "chance", "min_radius", "max_radius", "salt", "color"));
        String id = text(t, "id"), block = identifier(text(t, "block"));
        String label = t.has("label") ? text(t, "label") : id;
        String deep = t.has("deep_block") ? identifier(text(t, "deep_block")) : block;
        String dimension = t.has("dimension") ? identifier(text(t, "dimension")) : OreKind.OVERWORLD;
        String host = text(t, "host");
        for (String part : host.split(",", -1)) {
            part = part.trim();
            if (part.startsWith("#")) {
                if (!part.equals("#minecraft:base_stone_overworld") && !part.equals("#minecraft:base_stone_nether"))
                    throw new IllegalArgumentException("Unsupported host group: " + part);
            } else identifier(part);
        }
        boolean relative = switch (text(t, "height_mode")) {
            case "surface_depth" -> true;
            case "absolute_y" -> false;
            default -> throw new IllegalArgumentException("height_mode must be surface_depth or absolute_y");
        };
        if (relative && (t.has("min_y") || t.has("max_y"))
                || !relative && (t.has("min_depth") || t.has("max_depth")))
            throw new IllegalArgumentException("Use only the range matching height_mode");
        OreKind template = OreKind.surfaceDefaults().stream().filter(o -> o.id.equals(id) && o.blockId.equals(block))
                .findFirst().orElseGet(() -> OreKind.custom(block, label));
        int lo = relative ? template.minY : integer(t, "min_y"), hi = relative ? template.maxY : integer(t, "max_y");
        double near = relative ? number(t, "min_depth") : 0, far = relative ? number(t, "max_depth") : 100;
        long salt = template.salt;
        if (t.has("salt")) {
            try { salt = integral(t, "salt").longValueExact(); }
            catch (ArithmeticException e) { throw new IllegalArgumentException("salt must be a 64-bit integer", e); }
        }
        int color = template.color;
        if (t.has("color")) {
            String value = text(t, "color");
            if (!value.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException("color must be #RRGGBB");
            color = Integer.parseInt(value.substring(1), 16);
        }
        return new OreKind(id, label, block, deep, host, lo, hi, number(t, "chance"), number(t, "min_radius"),
                number(t, "max_radius"), salt, color, !t.has("active") || bool(t, "active"), dimension, relative, near, far);
    }

    public static String encode(OreProfile profile) {
        JsonObject root = new JsonObject();
        root.addProperty("format_version", 1); root.addProperty("enabled", profile.enabled());
        JsonArray entries = new JsonArray();
        for (OreKind ore : profile.rules()) {
            JsonObject t = new JsonObject();
            t.addProperty("id", ore.id); t.addProperty("label", ore.label);
            t.addProperty("block", ore.blockId); t.addProperty("deep_block", ore.deepBlockId);
            t.addProperty("dimension", ore.dimensionId); t.addProperty("host", ore.hostId); t.addProperty("active", ore.enabled);
            t.addProperty("height_mode", ore.surfaceRelative ? "surface_depth" : "absolute_y");
            if (ore.surfaceRelative) { t.addProperty("min_depth", ore.minDepth); t.addProperty("max_depth", ore.maxDepth); }
            else { t.addProperty("min_y", ore.minY); t.addProperty("max_y", ore.maxY); }
            t.addProperty("chance", ore.chance); t.addProperty("min_radius", ore.minRadius); t.addProperty("max_radius", ore.maxRadius);
            t.addProperty("salt", ore.salt); t.addProperty("color", String.format(java.util.Locale.ROOT, "#%06X", ore.color));
            entries.add(t);
        }
        root.add("rules", entries);
        return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root) + "\n";
    }

    private static JsonElement readValue(JsonReader reader, int depth) throws IOException {
        if (depth > 8) throw new IllegalArgumentException("JSON nesting exceeds 8 levels");
        return switch (reader.peek()) {
            case BEGIN_OBJECT -> {
                JsonObject object = new JsonObject(); reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    if (object.has(key)) throw new IllegalArgumentException("Duplicate JSON field: " + key);
                    object.add(key, readValue(reader, depth + 1));
                }
                reader.endObject(); yield object;
            }
            case BEGIN_ARRAY -> {
                JsonArray array = new JsonArray(); reader.beginArray();
                while (reader.hasNext()) array.add(readValue(reader, depth + 1));
                reader.endArray(); yield array;
            }
            case STRING -> new JsonPrimitive(reader.nextString());
            case NUMBER -> new JsonPrimitive(new BigDecimal(reader.nextString()));
            case BOOLEAN -> new JsonPrimitive(reader.nextBoolean());
            case NULL -> { reader.nextNull(); yield JsonNull.INSTANCE; }
            default -> throw new IllegalArgumentException("Expected JSON value at " + reader.getPath());
        };
    }

    private static JsonObject object(JsonElement value) {
        if (!value.isJsonObject()) throw new IllegalArgumentException("Expected JSON object");
        return value.getAsJsonObject();
    }
    private static void fields(JsonObject object, Set<String> allowed) {
        for (String key : object.keySet()) if (!allowed.contains(key)) throw new IllegalArgumentException("Unknown field: " + key);
    }
    private static JsonElement required(JsonObject object, String key) {
        JsonElement value = object.get(key);
        if (value == null || value.isJsonNull()) throw new IllegalArgumentException("Missing field: " + key);
        return value;
    }
    private static String text(JsonObject object, String key) {
        JsonElement value = required(object, key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw new IllegalArgumentException(key + " must be a string");
        return value.getAsString();
    }
    private static boolean bool(JsonObject object, String key) {
        JsonElement value = required(object, key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) throw new IllegalArgumentException(key + " must be boolean");
        return value.getAsBoolean();
    }
    private static BigDecimal integral(JsonObject object, String key) {
        JsonElement value = required(object, key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException(key + " must be numeric");
        return value.getAsBigDecimal();
    }
    private static int integer(JsonObject object, String key) {
        try { return integral(object, key).intValueExact(); }
        catch (ArithmeticException e) { throw new IllegalArgumentException(key + " must be a 32-bit integer", e); }
    }
    private static double number(JsonObject object, String key) { return integral(object, key).doubleValue(); }
    private static String identifier(String value) {
        if (!value.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw new IllegalArgumentException("Invalid block/dimension ID: " + value);
        return value;
    }
}
