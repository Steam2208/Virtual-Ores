package local.virtualores;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Config parsing and file safety without Minecraft bootstrap. */
public final class WorldPresetsTest {
    private static int checks;
    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
    private static void reject(String json, String message) throws Exception {
        boolean failed = false;
        try { WorldPresets.decode(json); }
        catch (IllegalArgumentException | java.io.IOException e) { failed = true; }
        check(failed, message);
    }
    public static void main(String[] args) throws Exception {
        String defaults = WorldPresets.encode(OreProfile.defaults());
        check(WorldPresets.encode(WorldPresets.decode(defaults)).equals(defaults), "built-in defaults round trip exactly");
        var modded = OreKind.custom("example:tin_ore", "Tin").inDimension("example:mines")
                .configured(true, -400, 120, .73, 2.5, 8, "minecraft:stone,minecraft:deepslate");
        var profile = new OreProfile(false, List.of(modded, OreKind.COAL.withDepth(12.5, 81.25)));
        String encoded = WorldPresets.encode(profile);
        check(WorldPresets.encode(WorldPresets.decode(encoded)).equals(encoded), "modded and fractional settings round trip");
        var reduced = JsonParser.parseString(defaults).getAsJsonObject();
        var rule = reduced.getAsJsonArray("rules").get(0).getAsJsonObject();
        for (String field : List.of("label", "deep_block", "dimension", "active", "salt", "color")) rule.remove(field);
        OreKind optional = WorldPresets.decode(reduced.toString()).rules().getFirst();
        check(optional.salt == OreKind.DIAMOND.salt && optional.enabled
                && optional.deepBlockId.equals(optional.blockId) && optional.dimensionId.equals(OreKind.OVERWORLD), "optional fields have stable defaults");
        String empty = "{\"format_version\":1,\"enabled\":false,\"rules\":[]}";
        check(!WorldPresets.decode(empty).enabled() && WorldPresets.decode(empty).rules().isEmpty(), "empty disabled profile is supported");
        reject("{}", "missing schema rejected");
        reject("null", "null root rejected");
        reject("[]", "array root rejected");
        reject(empty.replace("\"rules\":[]", "\"rules\":[null]"), "null rule rejected");
        reject(empty.replace("\"rules\":[]", "\"rules\":[],"), "trailing comma rejected");
        reject("[".repeat(10) + "0" + "]".repeat(10), "excessive nesting rejected");
        reject(empty.replace("version\":1", "version\":2"), "unknown version rejected");
        reject(empty.replace("false", "\"false\""), "quoted boolean rejected");
        reject(empty.replace("\"rules\":[]", "\"rules\":{}"), "non-array rules rejected");
        reject(empty.replace("\"enabled\":false", "\"enabled\":false,\"enabled\":true"), "duplicate keys rejected");
        reject(empty.replace("\"enabled\"", "\"enabld\""), "unknown fields rejected");
        reject(empty + " {}", "trailing data rejected");
        reject("// comment\n" + empty, "non-JSON comments rejected");
        reject(defaults.replace("0.4,", "\"0.4\","), "quoted chance rejected");
        reject(defaults.replace("0.4,", "1.01,"), "chance outside 0..1 rejected");
        reject(defaults.replace("0.4,", "1e9999,"), "non-finite chance rejected");
        reject(defaults.replace("0.4,", "NaN,"), "NaN rejected");
        reject(defaults.replace("\"surface_depth\"", "\"unknown\""), "unknown height mode rejected");
        reject(defaults.replace("\"min_depth\": 37.5", "\"min_depth\": -1"), "negative depth rejected");
        reject(defaults.replace("\"min_radius\": 2.5", "\"min_radius\": 13"), "invalid radius rejected");
        reject(defaults.replace("minecraft:diamond_ore", "bad ID"), "malformed block rejected");
        reject(defaults.replace("#minecraft:base_stone_overworld", "#example:unknown"), "unsupported host tag rejected");
        reject(defaults.replace("#minecraft:base_stone_overworld", "minecraft:stone,"), "empty host entry rejected");
        reject(defaults.replace("#40E9ED", "turquoise"), "invalid color rejected");
        var overflow = JsonParser.parseString(defaults).getAsJsonObject();
        overflow.getAsJsonArray("rules").get(0).getAsJsonObject().addProperty("salt", new java.math.BigDecimal("9223372036854775808"));
        reject(overflow.toString(), "overflow salt rejected");
        var duplicate = JsonParser.parseString(defaults).getAsJsonObject();
        duplicate.getAsJsonArray("rules").add(duplicate.getAsJsonArray("rules").get(0).deepCopy());
        reject(duplicate.toString(), "duplicate rule rejected");
        var many = JsonParser.parseString(defaults).getAsJsonObject();
        while (many.getAsJsonArray("rules").size() <= OreProfile.MAX_RULES)
            many.getAsJsonArray("rules").add(many.getAsJsonArray("rules").get(0).deepCopy());
        reject(many.toString(), "rule count limit enforced");
        var absolute = JsonParser.parseString(encoded).getAsJsonObject();
        var absRule = absolute.getAsJsonArray("rules").get(0).getAsJsonObject();
        absRule.addProperty("min_y", -2033); reject(absolute.toString(), "absolute range limit enforced");
        absRule.addProperty("min_y", -4.5); reject(absolute.toString(), "fractional Y rejected");
        absRule.addProperty("min_y", -400); absRule.addProperty("min_depth", 5);
        reject(absolute.toString(), "conflicting height ranges rejected");
        Path directory = Files.createTempDirectory("virtualores-presets-test-");
        try {
            Path file = directory.resolve("config").resolve(WorldPresets.FILE);
            check(WorldPresets.encode(WorldPresets.loadOrCreate(file)).equals(defaults), "missing config creates editable defaults");
            check(Files.readString(file).equals(defaults), "created file has complete schema");
            Files.writeString(file, encoded);
            check(WorldPresets.encode(WorldPresets.loadOrCreate(file)).equals(encoded), "existing custom config is used");
            check(Files.readString(file).equals(encoded), "custom config is never overwritten");
            WorldPresets.initialize(file);
            check(!WorldPresets.defaults().enabled() && WorldPresets.defaults().rules().size() == 2, "installation snapshot uses custom defaults");
            Files.writeString(file, "{");
            boolean failed = false;
            try { WorldPresets.initialize(file); } catch (IllegalStateException e) { failed = true; }
            check(failed && Files.readString(file).equals("{"), "invalid config fails explicitly without overwriting");
            check(!WorldPresets.defaults().enabled(), "failed load cannot partially replace active defaults");
            Files.writeString(file, " ".repeat(1_048_577));
            failed = false;
            try { WorldPresets.loadOrCreate(file); } catch (IllegalArgumentException e) { failed = true; }
            check(failed, "oversized file rejected");
            Files.writeString(file, defaults); WorldPresets.initialize(file);
            if (args.length == 1) {
                Path example = Path.of(args[0]); Files.createDirectories(example.toAbsolutePath().getParent());
                Files.writeString(example, defaults);
            }
        } finally {
            try (var paths = Files.walk(directory)) {
                for (Path p : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
        System.out.println("WORLD PRESETS PASS: " + checks + " parsing, validation and file-safety checks");
    }
}
