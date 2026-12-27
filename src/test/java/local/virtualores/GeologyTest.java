package local.virtualores;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Runs without Minecraft bootstrap. Assertions use explicit checks, not JVM defaults. */
public final class GeologyTest {
    private static int checks;
    private static void check(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        long start = System.nanoTime();
        filamentSpacingAndSamples();
        independentPreviewLayers();
        deterministicAndSeeded();
        heightsAndCandidateCoverage();
        allOreKindsExist();
        chunkMaskPersistence();
        customProfiles();
        surfaceDepth();
        survivalDensity();
        System.out.printf(java.util.Locale.ROOT, "PASS: %d geology/exhaustion checks in %.2f seconds%n", checks, (System.nanoTime() - start) / 1e9);
    }

    private static void filamentSpacingAndSamples() {
        Geology geology=new Geology(20261226L);
        List<Geology.Sample> full=geology.sample(0,-64,0,95,319,95,10000);
        check(full.equals(geology.sample(0,-64,0,95,319,95,10000)),"sample not deterministic");
        var counts=new java.util.HashMap<OreKind,Integer>();
        for (Geology.Sample p:full) {
            check(geology.oreAt(p.x(),p.y(),p.z())==p.ore(),"sample has wrong priority");
            check(p.y()>=p.ore().minY && p.y()<=p.ore().maxY,"filament height escaped band");
            counts.merge(p.ore(),1,Integer::sum);
            for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++) {
                if(dx==0 && dy==0 && dz==0)continue;
                check(geology.oreAt(p.x()+dx,p.y()+dy,p.z()+dz)==null,"touching ore blocks, including chunk boundary");
            }
        }
        for(OreKind ore:OreKind.values())check(counts.getOrDefault(ore,0)>2,"filament ore absent: "+ore);
        check(full.size()>200 && full.size()<20000,"unusable filament density");
        var limited=geology.sample(0,-64,0,95,319,95,7);
        for(OreKind ore:OreKind.values())check(limited.stream().filter(p -> p.ore()==ore).count()==7,"per-ore sample cap unfair");
        check(limited.equals(geology.sample(0,-64,0,95,319,95,7)),"reservoir sample unstable");
        var field=new FilamentField(-17);
        int negativeSites=0;
        for(int x=-20;x<=20;x++)for(int y=-20;y<=20;y++)for(int z=-20;z<=20;z++)if(field.site(x,y,z)) {
            negativeSites++;
            for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++)
                if(dx!=0||dy!=0||dz!=0)check(!field.site(x+dx,y+dy,z+dz),"negative/border site spacing");
        }
        check(negativeSites>100,"no negative-coordinate sites");
        boolean rejected=false;
        try {geology.sample(Integer.MIN_VALUE,0,0,Integer.MAX_VALUE,0,0,1);}catch(IllegalArgumentException e){rejected=true;}
        check(rejected,"oversized sample accepted");
        System.out.println("Filament block counts / 96 x 384 x 96: "+counts);
    }

    private static void independentPreviewLayers() {
        // Identical geometry is intentional: the second material is completely starved by priority.
        OreKind deep=OreKind.custom("fixture:deepslate_zinc_ore","Deep zinc")
                .configured(true,-32,32,1,12,12,"minecraft:deepslate");
        OreKind zinc=new OreKind("fixture:zinc_ore","Zinc","fixture:zinc_ore","fixture:zinc_ore",
                "minecraft:stone",deep.minY,deep.maxY,deep.chance,deep.minRadius,deep.maxRadius,
                deep.salt,deep.color,true);
        OreKind off=OreKind.custom("fixture:disabled_ore","Off").configured(false,-32,32,1,12,12,"minecraft:stone");
        OreKind zero=OreKind.custom("fixture:zero_ore","Zero").configured(true,-32,32,0,12,12,"minecraft:stone");
        for(int version:List.of(1,2)) {
            Geology mixed=new Geology(20261227L,List.of(deep,zinc,off,zero),version);
            check(mixed.sample(0,-32,0,31,32,31,100).stream().noneMatch(p -> p.ore()==zinc),"fixture must reproduce priority starvation");
            var layers=mixed.sampleLayers(0,-32,0,31,32,31,100);
            for(var ore:List.of(deep,zinc)) {
                var own=layers.stream().filter(p -> p.ore()==ore).toList();
                check(!own.isEmpty(),"potential variant missing: "+ore.id+" v"+version);
                check(own.equals(new Geology(20261227L,List.of(ore),version).sample(0,-32,0,31,32,31,100)),
                        "other rule suppressed/repositioned independent layer");
            }
            check(layers.stream().noneMatch(p -> p.ore()==off || p.ore()==zero),"disabled/zero rule leaked into engine layers");
            var reversed=new Geology(20261227L,List.of(zinc,deep),version).sampleLayers(0,-32,0,31,32,31,100);
            check(new HashSet<>(layers).equals(new HashSet<>(reversed)),"layer positions changed with priority order");
            check(layers.equals(mixed.sampleLayers(0,-32,0,31,32,31,100)),"layers not deterministic");
        }
        boolean rejected=false;
        try {new Geology(0).sampleLayers(0,0,0,200,200,200,10);}catch(IllegalArgumentException e){rejected=true;}
        check(rejected,"independent layers bypassed preview volume bound");
        System.out.println("PREVIEW LAYERS PASS: stone/deepslate variants survive priority, stable independent positions, v1/v2, caps and flags");
    }

    private static void deterministicAndSeeded() {
        Geology a = new Geology(123456789L), b = new Geology(123456789L), other = new Geology(-123456789L);
        Random r = new Random(7);
        List<int[]> coordinates = new ArrayList<>();
        List<OreKind> expected = new ArrayList<>();
        int differences = 0;
        for (int i = 0; i < 18000; i++) {
            int x = r.nextInt(2048) - 1024, y = r.nextInt(256) - 64, z = r.nextInt(2048) - 1024;
            OreKind ore = a.oreAt(x, y, z);
            coordinates.add(new int[]{x, y, z, i}); expected.add(ore);
            check(ore == b.oreAt(x, y, z), "same seed must match");
            if (ore != other.oreAt(x, y, z)) differences++;
        }
        Collections.shuffle(coordinates, new Random(9));
        for (int[] p : coordinates) check(a.oreAt(p[0], p[1], p[2]) == expected.get(p[3]), "mining order changed result");
        check(differences > 10, "seed has no meaningful influence");
        check(new Geology(Long.MIN_VALUE).oreAt(-30_000_000, -60, 30_000_000)
                == new Geology(Long.MIN_VALUE).oreAt(-30_000_000, -60, 30_000_000), "large/negative coords unstable");
    }

    private static void heightsAndCandidateCoverage() {
        Geology geology = new Geology(4938291L,OreKind.defaults(),1);
        for (int x = -50; x <= 50; x += 2) for (int z = -50; z <= 50; z += 2) {
            check(geology.oreAt(x, -65, z) == null, "below floor");
            check(geology.oreAt(x, 193, z) == null, "above bands");
        }
        for (OreKind kind : OreKind.values()) {
            List<Geology.Vein> candidates = geology.candidates(kind, -32, kind.minY, -32, 32, kind.maxY, 32);
            check(!candidates.isEmpty(), "no candidates: " + kind);
            for (int x = -30; x <= 30; x += 3) for (int z = -30; z <= 30; z += 3)
                for (int y = kind.minY; y <= kind.maxY; y += 3) {
                    if (geology.oreAt(x, y, z) != kind) continue;
                    boolean covered = false;
                    for (Geology.Vein vein : candidates) if (vein.contains(x, y, z)) { covered = true; break; }
                    check(covered, "search candidates missed ore at negative/cell boundary");
                }
        }
    }

    private static void allOreKindsExist() {
        Geology geology = new Geology(0L,OreKind.defaults(),1);
        var counts = new java.util.HashMap<OreKind, Integer>();
        int multiBlockVeins = 0;
        for (OreKind kind : OreKind.values()) {
            for (Geology.Vein v : geology.candidates(kind, -128, kind.minY, -128, 128, kind.maxY, 128)) {
                int count = 0;
                for (int x = (int) Math.floor(v.x() - v.rx()); x <= Math.ceil(v.x() + v.rx()); x++)
                    for (int y = Math.max(kind.minY, (int) Math.floor(v.y() - v.ry())); y <= Math.min(kind.maxY, Math.ceil(v.y() + v.ry())); y++)
                        for (int z = (int) Math.floor(v.z() - v.rz()); z <= Math.ceil(v.z() + v.rz()); z++)
                            if (v.contains(x, y, z) && geology.oreAt(x, y, z) == kind) count++;
                if (count > 1) multiBlockVeins++;
                counts.merge(kind, count, Integer::sum);
            }
            check(counts.getOrDefault(kind, 0) > 20, "missing ore: " + kind);
        }
        check(multiBlockVeins > 100, "not enough connected deposits");
        System.out.println("Blocks in candidate veins (includes boundary overlaps): " + counts);
    }

    private static void customProfiles() {
        OreKind custom = OreKind.custom("example:tin_ore", "Tin").configured(true,-40,-40,1,2,3,"minecraft:stone");
        Geology geology = new Geology(29, List.of(custom));
        check(!geology.candidates(custom,-100,-40,-100,100,-40,100).isEmpty(), "single-height rule has no veins");
        for (Geology.Vein v : geology.candidates(custom,-100,-40,-100,100,-40,100)) {
            check(v.ore() == custom && v.y() >= -40 && v.y() < -39, "custom rule identity/height changed");
            check(geology.oreAt((int)Math.floor(v.x()),-40,(int)Math.floor(v.z())) == custom, "custom block missing at centre");
        }
        OreKind off = custom.configured(false,-40,-40,1,2,3,"minecraft:stone");
        check(new Geology(29,List.of(off)).ores().isEmpty(), "disabled rule still generates");
        check(new Geology(29,List.of()).oreAt(0,0,0)==null, "empty profile generates ores");
        check(OreKind.custom("example:tin_ore", "Tin").salt == OreKind.custom("example:tin_ore", "Renamed").salt,
                "translation changed custom geology");
        for (double invalid : new double[]{Double.NaN,Double.POSITIVE_INFINITY,-.1,1.1}) {
            boolean rejected=false;
            try {custom.configured(true,-40,0,invalid,2,3,"minecraft:stone");} catch(IllegalArgumentException e){rejected=true;}
            check(rejected,"invalid density accepted");
        }
        long[] expected = {6791,2115,16580,13169,31586,124136,112850,221197};
        Geology legacy=new Geology(0,OreKind.defaults(),1);int index=0;
        for(OreKind ore:OreKind.values()) {
            long count=0;
            for(Geology.Vein v:legacy.candidates(ore,-128,ore.minY,-128,128,ore.maxY,128))
                for(int x=(int)Math.floor(v.x()-v.rx());x<=Math.ceil(v.x()+v.rx());x++)
                    for(int y=Math.max(ore.minY,(int)Math.floor(v.y()-v.ry()));y<=Math.min(ore.maxY,Math.ceil(v.y()+v.ry()));y++)
                        for(int z=(int)Math.floor(v.z()-v.rz());z<=Math.ceil(v.z()+v.rz());z++)
                            if(v.contains(x,y,z)&&legacy.oreAt(x,y,z)==ore)count++;
            check(count==expected[index++],"v1 world geometry changed for "+ore.id);
        }
    }

    private static void surfaceDepth() {
        OreKind ore=OreKind.custom("fixture:depth_ore","Depth").configured(true,-60,64,1,12,12,"minecraft:stone").withDepth(25,75);
        DepthHeight flat=new DepthHeight(-64,319,(x,z) -> 64);
        check(flat.atDepth(0,0,0)==64 && flat.atDepth(0,0,50)==0 && flat.atDepth(0,0,100)==-64,"depth endpoints and middle");
        check(flat.contains(ore,0,32,0) && flat.contains(ore,0,-32,0),"inclusive depth bounds");
        check(!flat.contains(ore,0,33,0) && !flat.contains(ore,0,-33,0),"depth band leaked");
        check(new DepthHeight(-464,511,(x,z)->112).atDepth(0,0,50)==-176,"custom bottom ignored");
        check(!new DepthHeight(-64,319,(x,z)->-65).contains(ore,0,-64,0),"void column generates ore");
        DepthHeight slope=new DepthHeight(-64,319,(x,z)->64+x+z);
        Geology geology=new Geology(20261227,List.of(ore),2,slope);
        var samples=geology.sample(-16,-64,-16,31,128,31,10000);
        check(!samples.isEmpty(),"relative sample empty");
        check(samples.equals(geology.sampleLayers(-16,-64,-16,31,128,31,10000)),"relative independent layers differ");
        check(samples.equals(new Geology(20261227,List.of(ore),2,slope).sample(-16,-64,-16,31,128,31,10000)),"relative sample nondeterministic");
        var candidates=geology.candidates(ore,-16,-64,-16,31,128,31);
        check(candidates.size()==samples.size(),"relative candidates disagree with sample");
        for(var v:candidates)check(v.contains((int)Math.floor(v.x()),(int)Math.floor(v.y()),(int)Math.floor(v.z())),"relative candidate contains rejected its centre");
        for(var p:samples) {
            check(slope.contains(ore,p.x(),p.y(),p.z()),"sample ignored local slope");
            check(geology.oreAt(p.x(),p.y(),p.z())==ore,"relative preview/runtime mismatch");
        }
        for(int x=-16;x<32;x++)for(int z=-16;z<32;z++) {
            check(!geology.withinHeight(ore,x,geology.lowerY(ore,x,z)-1,z),"below local band");
            check(!geology.withinHeight(ore,x,geology.upperY(ore,x,z)+1,z),"above local band");
        }
        OreKind all=ore.withDepth(0,100),surface=ore.withDepth(0,0),bottom=ore.withDepth(100,100);
        for(int x=-16;x<32;x++) {
            check(slope.contains(surface,x,slope.surfaceY(x,0),0),"0% not surface");
            check(!slope.contains(surface,x,slope.surfaceY(x,0)-1,0),"0% not a single layer");
            check(slope.contains(bottom,x,-64,0) && !slope.contains(bottom,x,-63,0),"100% not bottom");
            check(slope.contains(all,x,slope.surfaceY(x,0),0) && slope.contains(all,x,-64,0),"full depth omits endpoints");
        }
        var changed=ore.configured(false,-10,10,.4,1,2,"minecraft:deepslate").inDimension("fixture:dimension");
        check(changed.surfaceRelative && changed.minDepth==25 && changed.maxDepth==75,"mutator dropped depth mode");
        check(!changed.absoluteHeight().surfaceRelative,"absolute switch failed");
        for(double[] range:new double[][]{{-1,50},{0,101},{75,25},{Double.NaN,50},{0,Double.POSITIVE_INFINITY}}) {
            boolean rejected=false;try{ore.withDepth(range[0],range[1]);}catch(IllegalArgumentException expected){rejected=true;}
            check(rejected,"invalid depth accepted");
        }
        boolean missing=false,legacy=false;
        try{new Geology(1,List.of(ore));}catch(IllegalArgumentException expected){missing=true;}
        try{new Geology(1,List.of(ore),1,slope);}catch(IllegalArgumentException expected){legacy=true;}
        check(missing && legacy,"relative mode silently accepted without terrain or with legacy algorithm");
        for(int version:List.of(1,2)) {
            var original=new Geology(42,OreKind.defaults(),version);
            var supplied=new Geology(42,OreKind.defaults(),version,slope);
            check(original.sample(0,-64,0,31,192,31,100).equals(supplied.sample(0,-64,0,31,192,31,100)),"terrain changed legacy absolute geometry");
        }
        check(OreKind.surfaceDefaults().stream().allMatch(o->o.surfaceRelative),"new defaults not relative");
        System.out.println("SURFACE DEPTH ENGINE PASS: slopes, flat, void, unusual bottom, endpoints, candidates/layers/runtime, validation and legacy geometry");
    }

    private static void survivalDensity() {
        var oldRules=OreKind.defaults().stream().map(o->o.relativeTo(64,-64)).toList();
        var rules=OreKind.surfaceDefaults();
        var terrain=new DepthHeight(-64,319,(x,z)->64);
        long[] before=new long[8],after=new long[8];
        for(long seed:new long[]{0,20261227,-9173}) {
            var old=new Geology(seed,oldRules,2,terrain);
            var balanced=new Geology(seed,rules,2,terrain);
            for(var p:old.sample(-48,-64,-48,47,64,47,10000))
                before[oldRules.indexOf(p.ore())]++;
            for(var p:balanced.sample(-48,-64,-48,47,64,47,10000)) {
                after[rules.indexOf(p.ore())]++;
                check(balanced.oreAt(p.x(),p.y(),p.z())==p.ore(),"balanced preview/runtime mismatch");
            }
        }
        for(int i=0;i<rules.size();i++) {
            var ore=rules.get(i);var original=oldRules.get(i);
            check(ore.minDepth==original.minDepth && ore.maxDepth==original.maxDepth,"balance changed heights");
            check(after[i]>before[i],"balance did not increase "+ore.id);
            System.out.printf(java.util.Locale.ROOT,"SURVIVAL DENSITY %s: %.2f -> %.2f blocks/chunk (flat solid terrain, 108 chunks)%n",
                    ore.id,before[i]/108.0,after[i]/108.0);
        }
        check(after[6]>before[6]*2 && after[7]>before[7]*2,"starter resources still sparse");
        check(after[7]>after[6] && after[6]>after[0] && after[5]>after[0],"common ores not more abundant than diamonds");
        System.out.println("SURVIVAL BALANCE PASS: increased abundance, unchanged depth bands and deterministic preview/runtime");
    }

    private static void chunkMaskPersistence() {
        SpentMask mask = new SpentMask();
        Set<Integer> indices = new HashSet<>();
        for (int y = -64; y < 320; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int index = SpentMask.index(x, y, z, -64);
            check(indices.add(index), "chunk mask coordinate collision");
            if ((index % 17) == 0) {
                check(mask.mark(index), "first mark failed");
                check(!mask.mark(index), "mark must be idempotent");
            }
        }
        SpentMask restored = new SpentMask(mask.words());
        for (int index : indices) check(restored.contains(index) == ((index % 17) == 0), "exhaustion lost on reload");
        check(Arrays.equals(mask.words(), restored.words()), "serialized mask unstable");
        check(SpentMask.index(-1, -64, -1, -64) == SpentMask.index(15, -64, 15, -64), "negative chunk-local mapping");
        check(mask.words().length * 8 <= 12288, "mask larger than 12 KiB/chunk");
        boolean rejected = false;
        try { SpentMask.index(0, -65, 0, -64); } catch (IllegalArgumentException ex) { rejected = true; }
        check(rejected, "invalid height accepted");
    }
}
