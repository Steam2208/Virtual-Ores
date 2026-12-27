package local.virtualores;

import java.util.List;

/** Immutable rule. The eight original constants preserve v1 salts, order and geometry. */
public final class OreKind {
    public static final OreKind DIAMOND = legacy("diamond", "Алмаз", -60, 16, .30, 1.8, 2.8, 0x34c7a19bL, 0x40e9ed);
    public static final OreKind EMERALD = legacy("emerald", "Изумруд", -16, 192, .12, 1.2, 1.9, 0x798a23d1L, 0x37ed76);
    public static final OreKind GOLD = legacy("gold", "Золото", -60, 32, .38, 2, 3.2, 0x158fa7bcL, 0xffd24b);
    public static final OreKind LAPIS = legacy("lapis", "Лазурит", -60, 64, .40, 1.8, 2.8, 0x40fb821eL, 0x426bff);
    public static final OreKind REDSTONE = legacy("redstone", "Редстоун", -60, 16, .65, 2.2, 3.6, 0x5be91872L, 0xff4040);
    public static final OreKind COPPER = legacy("copper", "Медь", -16, 112, .75, 3, 4.8, 0x7613ac98L, 0xe59a6b);
    public static final OreKind IRON = legacy("iron", "Железо", -60, 80, .80, 2.6, 4.3, 0x2849de1fL, 0xd8c7b5);
    public static final OreKind COAL = legacy("coal", "Уголь", 0, 192, .85, 3, 4.8, 0x6ac937ebL, 0x999999);
    private static final List<OreKind> LEGACY = List.of(DIAMOND, EMERALD, GOLD, LAPIS, REDSTONE, COPPER, IRON, COAL);
    public static final String OVERWORLD = "minecraft:overworld";
    public static final String UNASSIGNED = "virtualores:unassigned";
    public final String id, label, blockId, deepBlockId, hostId, dimensionId;
    public final int minY, maxY, color;
    public final double chance, minRadius, maxRadius;
    public final long salt;
    public final boolean enabled, surfaceRelative;
    public final double minDepth, maxDepth;

    public OreKind(String id, String label, String blockId, String deepBlockId, String hostId,
                   int minY, int maxY, double chance, double minRadius, double maxRadius,
                   long salt, int color, boolean enabled) {
        this(id,label,blockId,deepBlockId,hostId,minY,maxY,chance,minRadius,maxRadius,salt,color,enabled,OVERWORLD);
    }
    public OreKind(String id, String label, String blockId, String deepBlockId, String hostId,
                   int minY, int maxY, double chance, double minRadius, double maxRadius,
                   long salt, int color, boolean enabled, String dimensionId) {
        this(id,label,blockId,deepBlockId,hostId,minY,maxY,chance,minRadius,maxRadius,salt,color,enabled,dimensionId,false,0,100);
    }
    public OreKind(String id, String label, String blockId, String deepBlockId, String hostId,
                   int minY, int maxY, double chance, double minRadius, double maxRadius,
                   long salt, int color, boolean enabled, String dimensionId,
                   boolean surfaceRelative, double minDepth, double maxDepth) {
        if (!Double.isFinite(minDepth) || !Double.isFinite(maxDepth) || minDepth<0 || maxDepth>100 || minDepth>maxDepth)
            throw new IllegalArgumentException("Depth must be 0..100%, from surface to bottom");
        if (dimensionId == null || !dimensionId.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
            throw new IllegalArgumentException("Invalid dimension: " + dimensionId);
        if (id == null || id.isBlank() || id.length() > 256 || label == null || label.length() > 256
                || blockId == null || deepBlockId == null || hostId == null
                || minY < -2032 || maxY > 2031 || minY > maxY
                || !Double.isFinite(chance) || chance < 0 || chance > 1
                || !Double.isFinite(minRadius) || !Double.isFinite(maxRadius)
                || minRadius < .5 || minRadius > maxRadius || maxRadius > 12)
            throw new IllegalArgumentException("Invalid ore rule: " + id);
        this.id = id; this.label = label; this.blockId = blockId; this.deepBlockId = deepBlockId;
        this.hostId = hostId; this.minY = minY; this.maxY = maxY; this.chance = chance;
        this.minRadius = minRadius; this.maxRadius = maxRadius; this.salt = salt;
        this.color = color & 0xffffff; this.enabled = enabled; this.dimensionId = dimensionId;
        this.surfaceRelative=surfaceRelative; this.minDepth=minDepth; this.maxDepth=maxDepth;
    }

    private static OreKind legacy(String id, String label, int lo, int hi, double chance,
                                  double min, double max, long salt, int color) {
        return new OreKind(id, label, "minecraft:" + id + "_ore", "minecraft:deepslate_" + id + "_ore",
                "#minecraft:base_stone_overworld", lo, hi, chance, min, max, salt, color, true);
    }
    public static OreKind[] values() { return LEGACY.toArray(OreKind[]::new); }
    public static List<OreKind> defaults() { return LEGACY; }
    public static List<OreKind> surfaceDefaults() {
        // New-world survival defaults. Saved rules and the legacy constants above stay unchanged.
        // Vanilla-inspired abundance, not a copy of vanilla veins, heights or biome restrictions.
        return LEGACY.stream().map(o -> {
            double[] balance=switch(o.id) {
                case "diamond" -> new double[]{.40,2.5,4};
                case "emerald" -> new double[]{.12,1.8,2.8};
                case "gold" -> new double[]{.55,3.5,5.5};
                case "lapis" -> new double[]{.55,3,4.5};
                case "redstone" -> new double[]{.95,6,9};
                case "copper" -> new double[]{.95,5,8};
                case "iron" -> new double[]{1,7,9.5};
                case "coal" -> new double[]{1,12,12};
                default -> throw new IllegalStateException(o.id);
            };
            return o.configured(o.enabled,o.minY,o.maxY,balance[0],balance[1],balance[2],o.hostId).relativeTo(64,-64);
        }).toList();
    }
    public OreKind withDepth(double near, double far) {
        return new OreKind(id,label,blockId,deepBlockId,hostId,minY,maxY,chance,minRadius,maxRadius,salt,color,enabled,dimensionId,true,near,far);
    }
    public OreKind absoluteHeight() {
        return new OreKind(id,label,blockId,deepBlockId,hostId,minY,maxY,chance,minRadius,maxRadius,salt,color,enabled,dimensionId);
    }
    public OreKind relativeTo(int surface,int bottom) {
        return withDepth(DepthHeight.percent(maxY,surface,bottom),DepthHeight.percent(minY,surface,bottom));
    }
    public OreKind configured(boolean active, int lo, int hi, double probability, double min, double max, String host) {
        return new OreKind(id, label, blockId, deepBlockId, host, lo, hi, probability, min, max, salt, color, active, dimensionId,
                surfaceRelative,minDepth,maxDepth);
    }
    public String key() { return dimensionId + "|" + id; }
    public OreKind inDimension(String dimension) {
        return new OreKind(id,label,blockId,deepBlockId,hostId,minY,maxY,chance,minRadius,maxRadius,salt,color,enabled,dimension,surfaceRelative,minDepth,maxDepth);
    }
    public static OreKind custom(String block, String label) {
        long salt = 0xcbf29ce484222325L;
        for (int i = 0; i < block.length(); i++) salt = (salt ^ block.charAt(i)) * 0x100000001b3L;
        return new OreKind(block, label, block, block, "#minecraft:base_stone_overworld",
                -60, 64, .35, 2, 3, salt, 0x338ced, true);
    }
    @Override public String toString() { return id; }
}
