package local.virtualores;

import java.util.ArrayList;
import java.util.List;

/** Deterministic 3D geology. Natural terrain is supplied explicitly; no chunk loads or mutable-world reads. */
public final class Geology {
    /** Algorithm version, independent from the unchanged chunk/SavedData envelope version. */
    public static final int VERSION = 2;
    public static final int STORAGE_VERSION = 1;
    public static final int CELL = 24;
    private final List<OreKind> ores;
    private final long seed;
    private final int version;
    private final FilamentField filaments;
    private final DepthHeight depth;

    public Geology(long seed) { this(seed, OreKind.defaults()); }
    public Geology(long seed, List<OreKind> rules) { this(seed,rules,VERSION); }
    public Geology(long seed, List<OreKind> rules, int version) { this(seed,rules,version,null); }
    public Geology(long seed, List<OreKind> rules, int version, DepthHeight depth) {
        if (version != 1 && version != VERSION) throw new IllegalArgumentException("Unknown geology algorithm: " + version);
        if (rules.stream().anyMatch(o -> o.surfaceRelative) && (depth==null || version!=2))
            throw new IllegalArgumentException("Surface-relative rules require terrain context and geology v2");
        this.depth=depth;
        this.seed = seed;
        this.version = version;
        this.filaments = new FilamentField(seed);
        this.ores = rules.stream().filter(o -> o.enabled && o.chance > 0).toList();
    }
    public int version() { return version; }
    public List<OreKind> ores() { return ores; }
    public int minimumY(OreKind ore) { return ore.surfaceRelative?depth.minY():ore.minY; }
    public int maximumY(OreKind ore) { return ore.surfaceRelative?depth.maxY():ore.maxY; }
    public int lowerY(OreKind ore,int x,int z) { return ore.surfaceRelative?depth.atDepth(x,z,ore.maxDepth):ore.minY; }
    public int upperY(OreKind ore,int x,int z) { return ore.surfaceRelative?depth.atDepth(x,z,ore.minDepth):ore.maxY; }
    public boolean withinHeight(OreKind ore,int x,int y,int z) {
        return ore.surfaceRelative?depth.contains(ore,x,y,z):y>=ore.minY && y<=ore.maxY;
    }

    private static long mix(long v) {
        v = (v ^ (v >>> 30)) * 0xbf58476d1ce4e5b9L;
        v = (v ^ (v >>> 27)) * 0x94d049bb133111ebL;
        return v ^ (v >>> 31);
    }

    private static double unit(long v) { return (mix(v) >>> 11) * 0x1.0p-53; }

    public Vein vein(OreKind ore, int gx, int gy, int gz) {
        if(ore.surfaceRelative)throw new IllegalArgumentException("Ellipsoids require an absolute legacy rule");
        if ((long) gy * CELL > ore.maxY || (long) (gy + 1) * CELL < ore.minY) return null;
        long h = mix(seed ^ ore.salt ^ mix(gx * 0x632be59bd9b4e019L)
                ^ mix(gy * 0x9e3779b97f4a7c15L) ^ mix(gz * 0x85157af5d66d27d5L));
        if (unit(h) >= ore.chance) return null;
        double x = gx * (double) CELL + unit(h + 1) * CELL;
        double z = gz * (double) CELL + unit(h + 2) * CELL;
        // Keep a candidate inside its height band, including partial cells at the boundaries.
        double lo = Math.max(gy * (double) CELL, ore.minY + 0.5);
        double hi = Math.min((gy + 1.0) * CELL, ore.maxY + 0.5);
        if (hi <= lo) {
            if (ore.minY != ore.maxY || Math.floorDiv(ore.minY, CELL) != gy) return null;
            hi = lo; // A one-block height band is valid; keep its centre in that layer.
        }
        double y = lo + unit(h + 3) * (hi - lo);
        double r = ore.minRadius + unit(h + 4) * (ore.maxRadius - ore.minRadius);
        return new Vein(ore, x, y, z, r, r * (0.65 + unit(h + 5) * 0.55),
                r * (0.8 + unit(h + 6) * 0.4));
    }

    public OreKind oreAt(int x, int y, int z) { return oreAt(x,y,z,ore -> true); }
    public OreKind oreAt(int x, int y, int z, java.util.function.Predicate<OreKind> allowed) {
        if (version == 2) {
            if (ores.isEmpty() || !filaments.site(x,y,z)) return null;
            double distance = Double.NaN;
            for (OreKind ore : ores) {
                if (!allowed.test(ore) || !withinHeight(ore,x,y,z)) continue;
                if (Double.isNaN(distance)) distance=filaments.distance(x,y,z);
                if (filaments.accepts(ore,x,y,z,distance)) return ore;
            }
            return null;
        }
        int gx = Math.floorDiv(x, CELL), gy = Math.floorDiv(y, CELL), gz = Math.floorDiv(z, CELL);
        for (OreKind ore : ores) {
            if (!allowed.test(ore) || !withinHeight(ore,x,y,z)) continue;
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++)
                for (int dz = -1; dz <= 1; dz++) {
                    Vein v = vein(ore, gx + dx, gy + dy, gz + dz);
                    if (v != null && v.contains(x, y, z)) return ore;
                }
        }
        return null;
    }

    /** Potential sites (v2) or ellipsoids (v1); callers still apply host-aware oreAt for priority. */
    public List<Vein> candidates(OreKind ore, int minX, int minY, int minZ,
                                 int maxX, int maxY, int maxZ) {
        List<Vein> result = new ArrayList<>();
        int lowY = Math.max(minY, minimumY(ore)), highY = Math.min(maxY, maximumY(ore));
        if (lowY > highY || !ores.contains(ore)) return result;
        if (version == 2) {
            for (int x=minX;x<=maxX;x++) for(int y=lowY;y<=highY;y++) for(int z=minZ;z<=maxZ;z++) {
                if (!filaments.site(x,y,z) || !filaments.accepts(ore,x,y,z,filaments.distance(x,y,z))
                        || !withinHeight(ore,x,y,z)) continue;
                result.add(new Vein(ore,x+.5,y+.5,z+.5,.5,.5,.5));
            }
            return result;
        }
        for (int gx = Math.floorDiv(minX, CELL) - 1; gx <= Math.floorDiv(maxX, CELL) + 1; gx++)
            for (int gy = Math.floorDiv(lowY, CELL) - 1; gy <= Math.floorDiv(highY, CELL) + 1; gy++)
                for (int gz = Math.floorDiv(minZ, CELL) - 1; gz <= Math.floorDiv(maxZ, CELL) + 1; gz++) {
                    Vein v = vein(ore, gx, gy, gz);
                    if (v != null && v.x + v.rx >= minX && v.x - v.rx <= maxX + 1
                            && v.y + v.ry >= lowY && v.y - v.ry <= highY + 1
                            && v.z + v.rz >= minZ && v.z - v.rz <= maxZ + 1) result.add(v);
                }
        return result;
    }

    public record Sample(int x, int y, int z, OreKind ore) {}

    /** Actual, priority-resolved block positions, deterministically reservoir-sampled per ore. */
    public List<Sample> sample(int minX,int minY,int minZ,int maxX,int maxY,int maxZ,int maxPerOre) {
        return sample(minX,minY,minZ,maxX,maxY,maxZ,maxPerOre,false);
    }

    /** Potential positions per material before host/priority resolution; layers may overlap.
     * Shared v2 site/distance work is computed once, rather than scanning the volume per rule.
     * This is a preview only: runtime oreAt and saved-world geometry remain unchanged. */
    public List<Sample> sampleLayers(int minX,int minY,int minZ,int maxX,int maxY,int maxZ,int maxPerOre) {
        return sample(minX,minY,minZ,maxX,maxY,maxZ,maxPerOre,true);
    }

    private List<Sample> sample(int minX,int minY,int minZ,int maxX,int maxY,int maxZ,int maxPerOre,boolean layers) {
        if (maxPerOre<1 || maxPerOre>10000) throw new IllegalArgumentException("Sample limit must be 1..10000");
        long sx=maxX-(long)minX+1,sy=maxY-(long)minY+1,sz=maxZ-(long)minZ+1;
        if(sx<=0 || sy<=0 || sz<=0 || sx>4_000_000L || sy>4_000_000L || sz>4_000_000L
                || sx*sy>4_000_000L || sx*sy*sz>4_000_000L)
            throw new IllegalArgumentException("Preview volume must be 1..4000000 blocks");
        var samples=new java.util.LinkedHashMap<OreKind,List<Sample>>();
        var counts=new java.util.HashMap<OreKind,Integer>();
        for(OreKind ore:ores)samples.put(ore,new ArrayList<>());
        if(ores.isEmpty())return List.of();
        int lo=Math.max(minY,ores.stream().mapToInt(this::minimumY).min().orElse(minY));
        int hi=Math.min(maxY,ores.stream().mapToInt(this::maximumY).max().orElse(maxY));
        for(int x=minX;x<=maxX;x++)for(int y=lo;y<=hi;y++)for(int z=minZ;z<=maxZ;z++) {
            if(!layers) {
                OreKind ore=oreAt(x,y,z);
                if(ore!=null)samplePoint(samples,counts,ore,x,y,z,maxPerOre);
                continue;
            }
            if(version==2 && !filaments.site(x,y,z))continue;
            double distance=version==2?filaments.distance(x,y,z):0;
            for(OreKind ore:ores) {
                if(!withinHeight(ore,x,y,z))continue;
                boolean accepted=version==2?filaments.accepts(ore,x,y,z,distance)
                        :oreAt(x,y,z,candidate -> candidate==ore)==ore;
                if(accepted)samplePoint(samples,counts,ore,x,y,z,maxPerOre);
            }
        }
        return samples.values().stream().flatMap(List::stream).toList();
    }
    private void samplePoint(java.util.Map<OreKind,List<Sample>> samples,java.util.Map<OreKind,Integer> counts,
                             OreKind ore,int x,int y,int z,int limit) {
        List<Sample> bucket=samples.get(ore);
        int count=counts.merge(ore,1,Integer::sum);
        Sample point=new Sample(x,y,z,ore);
        if(bucket.size()<limit)bucket.add(point);
        else {
            int index=(int)Long.remainderUnsigned(mix(seed ^ ore.salt ^ count),count);
            if(index<limit)bucket.set(index,point);
        }
    }

    public record Vein(OreKind ore, double x, double y, double z, double rx, double ry, double rz) {
        public boolean contains(int bx, int by, int bz) {
            if (!ore.surfaceRelative && (by < ore.minY || by > ore.maxY)) return false;
            double dx = (bx + 0.5 - x) / rx, dy = (by + 0.5 - y) / ry, dz = (bz + 0.5 - z) / rz;
            return dx * dx + dy * dy + dz * dz <= 1.0;
        }
    }
}
