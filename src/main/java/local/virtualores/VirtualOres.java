package local.virtualores;

import com.mojang.logging.LogUtils;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;

@Mod(VirtualOres.ID)
public final class VirtualOres {
    public static final String ID = "virtualores";
    public static final Logger LOG = LogUtils.getLogger();
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, ID);
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<ChunkLedger>> LEDGER =
            ATTACHMENTS.register("ledger", () -> AttachmentType.serializable(ChunkLedger::new).build());
    private static final ConcurrentHashMap<ServerLevel, RuntimeWorld> WORLDS = new ConcurrentHashMap<>();

    public VirtualOres(IEventBus modBus) {
        WorldPresets.initialize(net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve(WorldPresets.FILE));
        ATTACHMENTS.register(modBus);
        NeoForge.EVENT_BUS.addListener(this::levelLoad);
        NeoForge.EVENT_BUS.addListener(this::levelUnload);
        NeoForge.EVENT_BUS.addListener(this::chunkLoad);
        NeoForge.EVENT_BUS.addListener(this::chunkUnload);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        NeoForge.EVENT_BUS.addListener(this::commands);
        NeoForge.EVENT_BUS.addListener(this::serverStopped);
        LOG.info("Virtual Ores 0.4.1 loaded. New-world survival balance and natural air/fluid exposure; saved profiles preserved; /vore help.");
    }

    public static RuntimeWorld world(ServerLevel level) { return WORLDS.get(level); }
    public static boolean enabled(ServerLevel level) {
        RuntimeWorld state = world(level);
        return state != null && state.settings.enabled() && state.configured();
    }

    private void levelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) {
            WORLDS.computeIfAbsent(level, RuntimeWorld::new);
        }
    }
    private void levelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) WORLDS.remove(level);
    }
    private void chunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk) {
            RuntimeWorld state = world(level);
            if (state == null) return;
            if (event.isNewChunk() && enabled(level) && !chunk.hasData(LEDGER)) {
                // Only attach metadata here. No block/neighbor access before the chunk reaches FULL.
                ChunkLedger pending = new ChunkLedger();
                pending.pending = true;
                pending.minY = level.getMinBuildHeight();
                chunk.setData(LEDGER, pending);
                chunk.setUnsaved(true);
            }
            // Persist pending initialization: unloading/restarting must not strand oreless chunks.
            if (chunk.hasData(LEDGER) && chunk.getData(LEDGER).pending) state.fresh.add(chunk);
            else if (enabled(level)) state.borderChecks.add(chunk);
        }
    }
    private void chunkUnload(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            RuntimeWorld state = world(level);
            if (state != null) {
                state.fresh.remove(event.getChunk());
                state.borderChecks.remove(event.getChunk());
            }
        }
    }
    private void serverTick(ServerTickEvent.Post event) {
        for (ServerLevel level : event.getServer().getAllLevels()) {
            RuntimeWorld state = world(level);
            if (state != null) state.tick();
        }
        DebugCommands.tick(event.getServer());
    }
    private void commands(RegisterCommandsEvent event) { DebugCommands.register(event.getDispatcher()); }
    private void serverStopped(ServerStoppedEvent event) {
        WORLDS.keySet().removeIf(level -> level.getServer() == event.getServer());
        DebugCommands.clear(event.getServer());
    }
}
