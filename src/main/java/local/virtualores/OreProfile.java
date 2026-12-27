package local.virtualores;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Immutable, ordered per-world configuration. Never changed by the creation UI after world creation. */
public record OreProfile(boolean enabled, List<OreKind> rules, int geologyVersion) {
    public static final int VERSION = 5;
    public OreProfile(boolean enabled, List<OreKind> rules) { this(enabled,rules,Geology.VERSION); }
    public static final int MAX_RULES = 128;
    public OreProfile {
        if(geologyVersion!=1 && geologyVersion!=Geology.VERSION)
            throw new IllegalArgumentException("Unknown geology algorithm: " + geologyVersion);
        rules = List.copyOf(rules);
        if (rules.size() > MAX_RULES) throw new IllegalArgumentException("Maximum 128 ore rules");
        Set<String> ids = new HashSet<>(), outputs = new HashSet<>();
        for (OreKind ore : rules) {
            if (ore.surfaceRelative && geologyVersion!=2) throw new IllegalArgumentException("Percentage depth requires geology v2");
            if (!ids.add(ore.key())) throw new IllegalArgumentException("Duplicate rule: " + ore.id);
            if (ore.enabled) {
                if (ore.dimensionId.equals(OreKind.UNASSIGNED))
                    throw new IllegalArgumentException("Выберите измерение для " + ore.label);
                if (!outputs.add(ore.dimensionId+"|"+ore.blockId)) throw new IllegalArgumentException("Duplicate block: " + ore.blockId);
                if (!ore.deepBlockId.equals(ore.blockId) && !outputs.add(ore.dimensionId+"|"+ore.deepBlockId))
                    throw new IllegalArgumentException("Duplicate deep block: " + ore.deepBlockId);
            }
        }
    }
    public List<OreKind> rulesFor(String dimension) {
        return rules.stream().filter(r -> r.dimensionId.equals(dimension)).toList();
    }
    public static OreProfile defaults() { return new OreProfile(true, OreKind.surfaceDefaults()); }
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("profile_version", VERSION);
        tag.putInt("geology_version", geologyVersion);
        tag.putBoolean("enabled", enabled);
        ListTag entries = new ListTag();
        for (OreKind ore : rules) {
            CompoundTag t = new CompoundTag();
            t.putString("id", ore.id); t.putString("label", ore.label);
            t.putString("block", ore.blockId); t.putString("deep_block", ore.deepBlockId);
            t.putString("dimension", ore.dimensionId); t.putString("host", ore.hostId); t.putBoolean("active", ore.enabled);
            t.putInt("min_y", ore.minY); t.putInt("max_y", ore.maxY);
            t.putString("height_mode",ore.surfaceRelative?"surface_depth":"absolute_y");
            t.putDouble("min_depth",ore.minDepth); t.putDouble("max_depth",ore.maxDepth);
            t.putDouble("chance", ore.chance); t.putDouble("min_radius", ore.minRadius);
            t.putDouble("max_radius", ore.maxRadius); t.putLong("salt", ore.salt); t.putInt("color", ore.color);
            entries.add(t);
        }
        tag.put("rules", entries); return tag;
    }
    public static OreProfile load(CompoundTag tag) {
        if ((tag.getInt("profile_version") != 2 && tag.getInt("profile_version") != 3 && tag.getInt("profile_version") != 4 && tag.getInt("profile_version") != VERSION) || !tag.contains("rules", Tag.TAG_LIST))
            throw new IllegalArgumentException("Unknown or missing ore profile version");
        ListTag entries = tag.getList("rules", Tag.TAG_COMPOUND);
        if (entries.size() > MAX_RULES) throw new IllegalArgumentException("Too many ore rules");
        java.util.ArrayList<OreKind> rules = new java.util.ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag t = entries.getCompound(i);
            boolean relative=false;
            if(tag.getInt("profile_version")>=5) {
                String mode=t.getString("height_mode");
                if(!mode.equals("absolute_y") && !mode.equals("surface_depth"))
                    throw new IllegalArgumentException("Unknown height mode: "+mode);
                relative=mode.equals("surface_depth");
                if(!t.contains("min_depth",Tag.TAG_ANY_NUMERIC) || !t.contains("max_depth",Tag.TAG_ANY_NUMERIC))
                    throw new IllegalArgumentException("Missing depth range");
            }
            rules.add(new OreKind(t.getString("id"), t.getString("label"), t.getString("block"),
                    t.getString("deep_block"), t.getString("host"), t.getInt("min_y"), t.getInt("max_y"),
                    t.getDouble("chance"), t.getDouble("min_radius"), t.getDouble("max_radius"),
                    t.getLong("salt"), t.getInt("color"), t.getBoolean("active"),
                    tag.getInt("profile_version") < 4 ? OreKind.OVERWORLD : t.getString("dimension"),
                    relative,relative?t.getDouble("min_depth"):0,relative?t.getDouble("max_depth"):100));
        }
        return new OreProfile(tag.getBoolean("enabled"), rules,
                tag.getInt("profile_version")==2 ? 1 : tag.getInt("geology_version"));
    }
}
