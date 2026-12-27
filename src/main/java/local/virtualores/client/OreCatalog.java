package local.virtualores.client;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import local.virtualores.OreBlocks;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.feature.ScatteredOreFeature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.structure.templatesystem.RuleTest;

/** Candidates, not a promise to understand arbitrary custom generators. Unknown dimensions stay unknown. */
public final class OreCatalog {
    public record Entry(String id, String label, boolean standard, String host, Map<String,String> dimensionHosts) {
        public Set<String> dimensions() { return dimensionHosts.keySet(); }
        public String host(String dimension) { return dimensionHosts.getOrDefault(dimension,host); }
    }
    public static List<Entry> discover(RegistryAccess access, Registry<LevelStem> dimensions) {
        Map<String,Entry> entries=new TreeMap<>();
        for(Block block:BuiltInRegistries.BLOCK) if(looksLikeOre(block)) add(entries,block,false,"",null);
        // Registry scan also finds unused/custom-generator candidates without assigning them to the Overworld.
        access.registryOrThrow(Registries.CONFIGURED_FEATURE).forEach(f -> collect(entries,f,null));
        // Follow nested placed/configured features in the biomes actually reachable by each dimension.
        dimensions.entrySet().forEach(d -> {
            String id=d.getKey().location().toString();
            Set<ConfiguredFeature<?,?>> visited=new HashSet<>();
            Set<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> biomes=
                    new HashSet<>(d.getValue().generator().getBiomeSource().possibleBiomes());
            // Creation-time sources can omit biomes injected later (e.g. BetterNether).
            // Explicit biome classification supplies disabled candidates, not a reachability guarantee.
            // Only canonical dimensions use these tags; custom dimensions retain their own source.
            var tag=switch(id) {
                case "minecraft:overworld" -> net.minecraft.tags.BiomeTags.IS_OVERWORLD;
                case "minecraft:the_nether" -> net.minecraft.tags.BiomeTags.IS_NETHER;
                case "minecraft:the_end" -> net.minecraft.tags.BiomeTags.IS_END;
                default -> null;
            };
            if(tag!=null)access.registryOrThrow(Registries.BIOME).getTag(tag)
                    .ifPresent(values -> values.forEach(biomes::add));
            for(var biome:biomes) {
                Map<Integer,Set<net.minecraft.world.level.levelgen.placement.PlacedFeature>> features=new java.util.HashMap<>();
                var base=biome.value().getGenerationSettings().features();
                for(int step=0;step<base.size();step++) {
                    Set<net.minecraft.world.level.levelgen.placement.PlacedFeature> values=new HashSet<>();
                    base.get(step).forEach(h -> values.add(h.value()));features.put(step,values);
                }
                // Before a server exists, stock NeoForge biome modifiers may not yet be applied to Biome.
                // Read their data without mutating the creation registries or running arbitrary mod code.
                access.registry(net.neoforged.neoforge.registries.NeoForgeRegistries.Keys.BIOME_MODIFIERS).ifPresent(modifiers -> {
                    for(var modifier:modifiers)if(modifier instanceof net.neoforged.neoforge.common.world.BiomeModifiers.AddFeaturesBiomeModifier add
                            && add.biomes().contains(biome))
                        add.features().forEach(h -> features.computeIfAbsent(add.step().ordinal(),k -> new HashSet<>()).add(h.value()));
                    for(var modifier:modifiers)if(modifier instanceof net.neoforged.neoforge.common.world.BiomeModifiers.RemoveFeaturesBiomeModifier remove
                            && remove.biomes().contains(biome))
                        for(var step:remove.steps())for(var h:remove.features())
                            { var values=features.get(step.ordinal());if(values!=null)values.remove(h.value()); }
                });
                for(var step:features.values())for(var placed:step)placed.getFeatures().forEach(f -> {
                    if(visited.add(f))collect(entries,f,id);
                });
            }
        });
        return List.copyOf(entries.values());
    }
    private static void collect(Map<String,Entry> entries,ConfiguredFeature<?,?> feature,String dimension) {
        if(!(feature.config() instanceof OreConfiguration config))return;
        boolean standard=feature.feature() instanceof OreFeature || feature.feature() instanceof ScatteredOreFeature;
        for(var target:config.targetStates) {
            Block block=target.state.getBlock();
            // Vanilla uses OreFeature for dirt and decorative rock too. Modded untagged outputs are
            // explicitly offered as disabled candidates instead of being lost because of their names.
            if(!looksLikeOre(block) && !(standard && !BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("minecraft")
                    && usable(block) && !isHost(block)))continue;
            add(entries,block,standard,host(target.target),dimension);
        }
    }
    private static void add(Map<String,Entry> entries,Block block,boolean standard,String host,String dimension) {
        String id=BuiltInRegistries.BLOCK.getKey(block).toString();
        Entry previous=entries.get(id);
        Map<String,String> hosts=new LinkedHashMap<>(previous==null?Map.of():previous.dimensionHosts);
        if(dimension!=null)hosts.merge(dimension,host,OreCatalog::mergeHost);
        entries.put(id,new Entry(id,block.getName().getString(),standard || previous!=null && previous.standard,
                previous==null?host:mergeHost(previous.host,host),Map.copyOf(hosts)));
    }
    private static String mergeHost(String a,String b) {
        if(a.isEmpty())return b;if(b.isEmpty() || a.equals(b))return a;
        if(overworldHost(a) && overworldHost(b))return "#minecraft:base_stone_overworld";
        // An ore may legitimately replace several blocks (e.g. BetterNether ruby in
        // netherrack and soul soil). Preserve the union instead of losing it as "?".
        return java.util.stream.Stream.concat(java.util.Arrays.stream(a.split(",")),java.util.Arrays.stream(b.split(",")))
                .map(String::trim).distinct().sorted().collect(java.util.stream.Collectors.joining(","));
    }
    private static boolean overworldHost(String id) {
        return id.equals("#minecraft:base_stone_overworld") || id.equals("minecraft:stone") || id.equals("minecraft:deepslate");
    }
    private static boolean isHost(Block block) {
        return block.builtInRegistryHolder().tags().anyMatch(t -> t.location().getPath().startsWith("base_stone")
                || t.location().getPath().equals("stones") || t.location().getPath().equals("ore_bearing_ground/stone"));
    }
    private static String host(RuleTest test) {
        JsonElement encoded=RuleTest.CODEC.encodeStart(JsonOps.INSTANCE,test).result().orElse(null);
        if(encoded!=null && encoded.isJsonObject()) {
            var obj=encoded.getAsJsonObject();
            if(obj.has("block")) {
                String id=obj.get("block").getAsString();
                try { OreBlocks.requireBlock(id);return id; } catch(IllegalArgumentException ignored) {}
            }
            if(obj.has("tag")) {
                String tag=obj.get("tag").getAsString();
                // Keep stone/deepslate variants separate instead of enabling both on all OW stone.
                if(tag.equals("minecraft:stone_ore_replaceables"))return "minecraft:stone";
                if(tag.equals("minecraft:deepslate_ore_replaceables"))return "minecraft:deepslate";
                if(tag.equals("minecraft:base_stone_overworld") || tag.equals("minecraft:base_stone_nether"))return "#"+tag;
            }
        }
        for(Block candidate:List.of(Blocks.STONE,Blocks.DEEPSLATE,Blocks.NETHERRACK,Blocks.END_STONE))
            if(test.test(candidate.defaultBlockState(),RandomSource.create(0)))
                return BuiltInRegistries.BLOCK.getKey(candidate).toString();
        return "";
    }
    public static boolean looksLikeOre(Block block) {
        String path=BuiltInRegistries.BLOCK.getKey(block).getPath();
        boolean named=java.util.Arrays.stream(path.split("[/_]" )).anyMatch(s -> s.equals("ore") || s.equals("ores"))
                || path.equals("ancient_debris");
        boolean tagged=block.builtInRegistryHolder().tags().anyMatch(t ->
                (t.location().getNamespace().equals("c") || t.location().getNamespace().equals("forge"))
                && (t.location().getPath().equals("ores") || t.location().getPath().startsWith("ores/")));
        return (named || tagged) && usable(block);
    }
    private static boolean usable(Block block) {
        try { OreBlocks.requireBlock(BuiltInRegistries.BLOCK.getKey(block).toString());return true; }
        catch(IllegalArgumentException e){return false;}
    }
}
