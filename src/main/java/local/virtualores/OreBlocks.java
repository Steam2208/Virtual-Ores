package local.virtualores;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class OreBlocks {
    private OreBlocks() {}
    public static boolean host(BlockState s) {
        return s.is(Blocks.STONE) || s.is(Blocks.DEEPSLATE) || s.is(Blocks.TUFF)
                || s.is(Blocks.GRANITE) || s.is(Blocks.DIORITE) || s.is(Blocks.ANDESITE);
    }
    public static Block requireBlock(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        if (key == null || !BuiltInRegistries.BLOCK.containsKey(key))
            throw new IllegalArgumentException("Unknown block: " + id);
        Block block = BuiltInRegistries.BLOCK.get(key);
        if (block == Blocks.AIR || block == Blocks.CAVE_AIR || block == Blocks.VOID_AIR
                || !block.defaultBlockState().getFluidState().isEmpty() || block.defaultBlockState().hasBlockEntity())
            throw new IllegalArgumentException("Not a solid ore/host block: " + id);
        return block;
    }
    public static BlockState state(OreKind kind, BlockState host, int y) {
        boolean deep = host.is(Blocks.DEEPSLATE) || host.is(Blocks.TUFF) || y < 0;
        return requireBlock(deep ? kind.deepBlockId : kind.blockId).defaultBlockState();
    }
    public static boolean ore(BlockState state) {
        for (OreKind kind : OreKind.defaults())
            if (state.is(requireBlock(kind.blockId)) || state.is(requireBlock(kind.deepBlockId))) return true;
        return false;
    }
    public static boolean generatedResource(BlockState s) {
        return ore(s) || s.is(Blocks.RAW_IRON_BLOCK) || s.is(Blocks.RAW_COPPER_BLOCK);
    }

    /** Resolved once per world. Missing active blocks fail loudly rather than silently deleting ore. */
    public static final class Palette {
        private final Map<Block, OreKind> outputs = new HashMap<>();
        private final Map<OreKind, Resolved> rules = new HashMap<>();
        public Palette(OreProfile profile) {
            for (OreKind kind : profile.rules()) if (kind.enabled) {
                Block normal = requireBlock(kind.blockId), deep = requireBlock(kind.deepBlockId);
                var hosts = new java.util.ArrayList<Host>();
                for (String part : kind.hostId.split(",", -1)) {
                    part = part.trim();
                    if (part.startsWith("#")) {
                        ResourceLocation id = ResourceLocation.tryParse(part.substring(1));
                        if (id == null || !(id.toString().equals("minecraft:base_stone_overworld")
                                || id.toString().equals("minecraft:base_stone_nether")))
                            throw new IllegalArgumentException("Use host block IDs or a supported base_stone group");
                        TagKey<Block> tag = TagKey.create(Registries.BLOCK, id);
                        if (BuiltInRegistries.BLOCK.getTag(tag).isEmpty())
                            throw new IllegalArgumentException("Unknown/empty host tag: " + part);
                        hosts.add(new Host(null, tag));
                    } else hosts.add(new Host(requireBlock(part), null));
                }
                rules.put(kind, new Resolved(normal.defaultBlockState(), deep.defaultBlockState(), java.util.List.copyOf(hosts)));
                outputs.put(normal, kind); outputs.put(deep, kind);
                // Vanilla noise veins also contain raw metal blocks, but only strip selected metals.
                if (kind.blockId.equals("minecraft:iron_ore")) outputs.put(Blocks.RAW_IRON_BLOCK, kind);
                if (kind.blockId.equals("minecraft:copper_ore")) outputs.put(Blocks.RAW_COPPER_BLOCK, kind);
            }
        }
        public boolean ore(BlockState state) { return outputs.containsKey(state.getBlock()); }
        public boolean host(OreKind kind, BlockState state) {
            Resolved r = rules.get(kind);
            if (r != null) for (Host h : r.hosts)
                if (h.tag != null ? state.is(h.tag) : state.is(h.block)) return true;
            return false;
        }
        public boolean anyHost(BlockState state) {
            for (OreKind kind : rules.keySet()) if (host(kind, state)) return true;
            return false;
        }
        public BlockState state(OreKind kind, BlockState host, int y) {
            Resolved r = rules.get(kind);
            return host.is(Blocks.DEEPSLATE) || host.is(Blocks.TUFF) || y < 0 ? r.deep : r.normal;
        }
        public BlockState replacement(BlockState ore, int y) {
            OreKind kind = outputs.get(ore.getBlock());
            Resolved r = rules.get(kind);
            // The output block cannot reveal which original host it replaced. Use the
            // first (catalog-sorted) target as a deterministic cleanup representative.
            // Single explicit hosts and the legacy Overworld group retain their old inverse.
            Host first = r.hosts.getFirst();
            if (first.block != null) return first.block.defaultBlockState();
            if (first.tag.location().toString().equals("minecraft:base_stone_nether"))
                return Blocks.NETHERRACK.defaultBlockState();
            return (y < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState();
        }
        private record Host(Block block, TagKey<Block> tag) {}
        private record Resolved(BlockState normal, BlockState deep, java.util.List<Host> hosts) {}
    }
}
