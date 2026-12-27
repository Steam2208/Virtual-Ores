package local.virtualores;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

public final class RuntimeWorld {
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final int IMMEDIATE_BUDGET = 512;
    private static final int QUEUE_CAP = 32768;
    public final ServerLevel level;
    public final WorldSettings settings;
    public final Geology geology;
    public final OreBlocks.Palette palette;
    private final boolean configured;
    public final ConcurrentLinkedQueue<LevelChunk> fresh = new ConcurrentLinkedQueue<>();
    public final ConcurrentLinkedQueue<LevelChunk> borderChecks = new ConcurrentLinkedQueue<>();
    private final ArrayDeque<BlockPos> exposureQueue = new ArrayDeque<>();
    private final Set<Long> queued = new HashSet<>();
    private int muted, immediate;
    public long revealed, stripped, dropped;

    public RuntimeWorld(ServerLevel level) {
        this.level = level;
        // One saved profile and enable switch for the whole save, stored in the Overworld.
        ServerLevel owner = level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)
                ? level : level.getServer().overworld();
        // Load fires before initial spawn generation. Only truly new saves get the enabled fallback;
        // an existing save without our settings stays untouched, and stored settings always win.
        settings = owner.getDataStorage().computeIfAbsent(
                WorldSettings.factoryFor(level.getServer().getWorldData().overworldData().isInitialized()), WorldSettings.FILE);
        var rules = settings.profile().rulesFor(level.dimension().location().toString());
        configured = rules.stream().anyMatch(r -> r.enabled);
        geology = new Geology(level.getSeed(), rules, settings.profile().geologyVersion(),
                TerrainSurface.create(level.getChunkSource().getGenerator(),level.getChunkSource().randomState(),level,level.dimensionType().hasCeiling()));
        palette = new OreBlocks.Palette(new OreProfile(settings.enabled(),rules,settings.profile().geologyVersion()));
    }

    public boolean configured() {
        return configured;
    }

    public LevelChunk loadedChunk(BlockPos pos) {
        // Never getChunk(): that could synchronously generate terrain during a block update.
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
    }

    public ChunkLedger ledger(LevelChunk chunk) {
        if (chunk == null || !chunk.hasData(VirtualOres.LEDGER)) return null;
        ChunkLedger data = chunk.getData(VirtualOres.LEDGER);
        return data.eligible && data.minY == level.getMinBuildHeight() ? data : null;
    }

    public boolean spent(ChunkLedger data, BlockPos pos) {
        return data.spent.contains(SpentMask.index(pos.getX(), pos.getY(), pos.getZ(), data.minY));
    }

    private void mark(LevelChunk chunk, ChunkLedger data, BlockPos pos) {
        if (data.spent.mark(SpentMask.index(pos.getX(), pos.getY(), pos.getZ(), data.minY))) chunk.setUnsaved(true);
    }

    /** Called at RETURN of the real chunk write, including commands and non-player mining. */
    public void changed(LevelChunk chunk, BlockPos pos, BlockState old, BlockState now) {
        if (muted != 0 || !level.getServer().isSameThread()
                || old == null || old == now || level.isOutsideBuildHeight(pos)) return;
        ChunkLedger data = ledger(chunk);
        if (data == null && chunk.hasData(VirtualOres.LEDGER)) {
            ChunkLedger pending = chunk.getData(VirtualOres.LEDGER);
            if (pending.pending && pending.minY == level.getMinBuildHeight()) data = pending;
        }
        if (data == null) return;
        // Includes player/machine placement and moving stone: restored stone is never a new lottery ticket.
        if (palette.anyHost(old) || palette.anyHost(now) || palette.ore(old)) mark(chunk, data, pos);
        if (settings.enabled() && !old.isAir() && (now.isAir() || !now.getFluidState().isEmpty())) {
            if (immediate++ < IMMEDIATE_BUDGET) exposeAround(pos);
            else enqueue(pos);
        }
    }

    private void enqueue(BlockPos pos) {
        if (queued.contains(pos.asLong())) return;
        if (exposureQueue.size() >= QUEUE_CAP) { dropped++; return; }
        queued.add(pos.asLong());
        exposureQueue.add(pos.immutable());
    }

    private void exposeAround(BlockPos source) {
        LevelChunk sourceChunk = loadedChunk(source);
        if (sourceChunk == null) return;
        BlockState open = sourceChunk.getBlockState(source);
        if (!open.isAir() && open.getFluidState().isEmpty()) return;
        for (Direction direction : DIRECTIONS) reveal(source.relative(direction));
    }

    private void reveal(BlockPos pos) { reveal(pos,3); }

    private void reveal(BlockPos pos, int flags) {
        if (level.isOutsideBuildHeight(pos)) return;
        LevelChunk chunk = loadedChunk(pos);
        ChunkLedger data = ledger(chunk);
        if (data == null || spent(data, pos)) return;
        BlockState old = chunk.getBlockState(pos);
        if (!palette.anyHost(old)) return;
        OreKind kind = geology.oreAt(pos.getX(), pos.getY(), pos.getZ(), k -> palette.host(k, old));
        if (kind == null || !palette.host(kind, old)) return;
        muted++;
        try {
            if (level.setBlock(pos, palette.state(kind, old, pos.getY()), flags)) {
                mark(chunk, data, pos);
                revealed++;
            }
        } finally { muted--; }
    }

    private void initialize(LevelChunk chunk) {
        if (chunk.hasData(VirtualOres.LEDGER) && chunk.getData(VirtualOres.LEDGER).eligible) return;
        ChunkLedger data = chunk.hasData(VirtualOres.LEDGER) ? chunk.getData(VirtualOres.LEDGER) : new ChunkLedger();
        if (data.minY != level.getMinBuildHeight()) data = new ChunkLedger();
        data.minY = level.getMinBuildHeight();
        // OreFeature is suppressed separately. This final pass also catches vanilla noise-generated
        // large iron/copper veins, raw ore blocks, and structure placements in NEW chunks only.
        muted++;
        try {
            LevelChunkSection[] sections = chunk.getSections();
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int section = 0; section < sections.length; section++) {
                LevelChunkSection cells = sections[section];
                if (!cells.maybeHas(palette::ore)) continue;
                int baseY = level.getMinBuildHeight() + section * 16;
                for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                    if (!palette.ore(cells.getBlockState(x, y, z))) continue;
                    pos.set(chunk.getPos().getMinBlockX() + x, baseY + y, chunk.getPos().getMinBlockZ() + z);
                    if (spent(data, pos)) continue; // Do not delete player/machine placements while pending.
                    chunk.setBlockState(pos, palette.replacement(cells.getBlockState(x, y, z), pos.getY()), false);
                    level.getChunkSource().blockChanged(pos);
                    stripped++;
                }
            }
            data.eligible = true;
            data.pending = false;
            data.naturalExposure = true;
            chunk.setData(VirtualOres.LEDGER, data);
            chunk.setUnsaved(true);
        } finally { muted--; }
        revealNatural(chunk, null);
        borderChecks.add(chunk);
    }

    /** Scan new terrain once, then only the shared face when a neighbor becomes available. */
    private void revealNatural(LevelChunk chunk, Direction face) {
        ChunkLedger data=ledger(chunk);
        if(data==null || !data.naturalExposure)return;
        int minX=chunk.getPos().getMinBlockX(),minZ=chunk.getPos().getMinBlockZ();
        int loX=face==Direction.EAST?15:0,hiX=face==Direction.WEST?0:15;
        int loZ=face==Direction.SOUTH?15:0,hiZ=face==Direction.NORTH?0:15;
        var pos=new BlockPos.MutableBlockPos();
        var neighbor=new BlockPos.MutableBlockPos();
        var sections=chunk.getSections();
        for(int section=0;section<sections.length;section++) {
            var cells=sections[section];
            if(!cells.maybeHas(palette::anyHost))continue;
            int baseY=level.getMinBuildHeight()+section*16;
            for(int y=0;y<16;y++)for(int z=loZ;z<=hiZ;z++)for(int x=loX;x<=hiX;x++) {
                BlockState host=cells.getBlockState(x,y,z);
                if(!palette.anyHost(host))continue;
                pos.set(minX+x,baseY+y,minZ+z);
                if(spent(data,pos))continue;
                for(Direction direction:DIRECTIONS) {
                    if(face!=null && direction!=face)continue;
                    neighbor.setWithOffset(pos,direction);
                    if(level.isOutsideBuildHeight(neighbor))continue;
                    LevelChunk adjacent=(neighbor.getX()>>4)==chunk.getPos().x && (neighbor.getZ()>>4)==chunk.getPos().z
                            ?chunk:loadedChunk(neighbor);
                    if(adjacent==null)continue; // Never interpret an unloaded neighbor as air.
                    BlockState open=adjacent.getBlockState(neighbor);
                    if(!open.isAir() && open.getFluidState().isEmpty())continue;
                    ChunkLedger adjacentData=adjacent.hasData(VirtualOres.LEDGER)?adjacent.getData(VirtualOres.LEDGER):null;
                    // A cross-chunk opening is trusted only after that chunk was finalized by us;
                    // an untracked/old chunk may contain a player-made opening.
                    if(adjacent!=chunk && (adjacentData==null || !adjacentData.naturalExposure))continue;
                    // A player-created opening while initialization was pending is not natural air.
                    if(adjacentData!=null && adjacentData.minY==level.getMinBuildHeight() && spent(adjacentData,neighbor))continue;
                    // Client/light update, but no neighbor/shape recursion into unloaded chunks.
                    reveal(pos,net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);
                    break;
                }
            }
        }
    }

    private void revealBorders(LevelChunk chunk) {
        for(Direction direction:DIRECTIONS) {
            if(direction.getAxis().isVertical())continue;
            LevelChunk neighbor=level.getChunkSource().getChunkNow(chunk.getPos().x+direction.getStepX(),chunk.getPos().z+direction.getStepZ());
            if(neighbor==null)continue;
            revealNatural(chunk,direction);
            revealNatural(neighbor,direction.getOpposite());
        }
    }

    public void tick() {
        immediate = 0;
        if (!settings.enabled() || !configured()) {
            exposureQueue.clear(); queued.clear(); borderChecks.clear(); return;
        }
        // ChunkEvent.Load can fire before FULL. Delay ALL chunk/level interactions until a later tick.
        for (int i = 0, count = Math.min(4, fresh.size()); i < count; i++) {
            LevelChunk chunk = fresh.poll();
            if (chunk == null) break;
            LevelChunk current = level.getChunkSource().getChunkNow(chunk.getPos().x, chunk.getPos().z);
            if (current == chunk) initialize(chunk);
            else fresh.add(chunk); // Unload events remove abandoned entries.
        }
        for(int i=0,count=Math.min(4,borderChecks.size());i<count;i++) {
            LevelChunk chunk=borderChecks.poll();
            if(chunk==null)break;
            if(level.getChunkSource().getChunkNow(chunk.getPos().x,chunk.getPos().z)==chunk)revealBorders(chunk);
            else borderChecks.add(chunk);
        }
        for (int i = 0; i < 256 && !exposureQueue.isEmpty(); i++) {
            BlockPos pos = exposureQueue.remove();
            queued.remove(pos.asLong());
            exposeAround(pos);
        }
    }

    public int backlog() { return exposureQueue.size(); }
}
