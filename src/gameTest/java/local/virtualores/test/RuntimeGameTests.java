package local.virtualores.test;

import local.virtualores.ChunkLedger;
import local.virtualores.Geology;
import local.virtualores.OreBlocks;
import local.virtualores.OreKind;
import local.virtualores.RuntimeWorld;
import local.virtualores.VirtualOres;
import local.virtualores.WorldSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Separate development mod; never included in the installed production JAR. */
@Mod("virtualores_test")
@PrefixGameTestTemplate(false)
public final class RuntimeGameTests {
    private static final net.neoforged.neoforge.registries.DeferredRegister.Blocks BLOCKS =
            net.neoforged.neoforge.registries.DeferredRegister.createBlocks("virtualores_test");
    static {
        // Deliberately >128 candidates; the last crystal has neither an ore-shaped ID nor ore tags.
        for(int i=0;i<140;i++)BLOCKS.registerSimpleBlock(String.format(java.util.Locale.ROOT,"ore_catalog_%03d",i),
                net.minecraft.world.level.block.state.BlockBehaviour.Properties.of().strength(3));
        BLOCKS.registerSimpleBlock("aa_modifier",net.minecraft.world.level.block.state.BlockBehaviour.Properties.of().strength(3));
        BLOCKS.registerSimpleBlock("zz_matrix",net.minecraft.world.level.block.state.BlockBehaviour.Properties.of().strength(3));
        for(String id:java.util.List.of("zinc_ore","deepslate_zinc_ore","injected_nether_ore"))
            BLOCKS.registerSimpleBlock(id,net.minecraft.world.level.block.state.BlockBehaviour.Properties.of().strength(3));
    }
    public RuntimeGameTests(IEventBus bus) {
        BLOCKS.register(bus);
        bus.addListener((RegisterGameTestsEvent event) -> event.register(RuntimeGameTests.class));
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        VirtualOres.LOG.info("GAME TEST PASS: {}", message);
    }

    private static void worldPresetIsolation(ServerLevel level) {
        String initial = local.virtualores.WorldPresets.encode(local.virtualores.WorldPresets.defaults());
        CompoundTag stored = VirtualOres.world(level).settings.save(new CompoundTag(), level.registryAccess());
        java.nio.file.Path temporary = null;
        try {
            var installed = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve(local.virtualores.WorldPresets.FILE);
            require(java.nio.file.Files.isRegularFile(installed)
                    && local.virtualores.WorldPresets.encode(local.virtualores.WorldPresets.loadOrCreate(installed)).equals(initial),
                    "mod startup creates and reads the complete installation preset file");
            temporary = java.nio.file.Files.createTempFile("virtualores-preset-isolation-", ".json");
            var custom = new local.virtualores.OreProfile(false, java.util.List.of(
                    OreKind.IRON.configured(true, -32, 48, .67, 2.5, 5, "minecraft:stone").withDepth(15.5, 86.25)));
            String encoded = local.virtualores.WorldPresets.encode(custom);
            java.nio.file.Files.writeString(temporary, encoded);
            local.virtualores.WorldPresets.initialize(temporary);
            WorldSettings created = WorldSettings.factoryFor(false).constructor().get();
            require(!created.enabled() && created.profile().rules().size() == 1
                    && created.profile().rules().getFirst().minDepth == 15.5,
                    "new save uses the configured switch, exact rule list and fractional depth");
            require(local.virtualores.WorldPresets.encode(new WorldSettings().profile()).equals(encoded),
                    "direct new-world settings use the installation preset");
            WorldSettings existing = WorldSettings.factoryFor(true).constructor().get();
            require(!existing.enabled() && !existing.profile().rules().getFirst().surfaceRelative,
                    "existing save without a profile ignores installation defaults and stays disabled");
            require(WorldSettings.load(stored, level.registryAccess()).save(new CompoundTag(), level.registryAccess()).equals(stored),
                    "saved world NBT is unchanged by a different installation preset");
            CompoundTag withoutProfile = stored.copy(); withoutProfile.remove("profile");
            require(WorldSettings.load(withoutProfile, level.registryAccess()).profile().geologyVersion() == 1,
                    "legacy saved settings without profile keep legacy geology, not config rules");
            java.nio.file.Files.writeString(temporary, initial);
            local.virtualores.WorldPresets.initialize(temporary);
            require(local.virtualores.WorldPresets.encode(created.profile()).equals(encoded)
                    && !created.enabled() && VirtualOres.world(level).settings.save(new CompoundTag(), level.registryAccess()).equals(stored),
                    "changing defaults cannot mutate a captured profile or the live world's settings");
            VirtualOres.LOG.info("WORLD PRESETS RUNTIME PASS: startup file, new defaults and saved-world isolation");
        } catch (java.io.IOException e) {
            throw new AssertionError("Preset file integration failed", e);
        } finally {
            if (temporary != null) {
                try {
                    java.nio.file.Files.writeString(temporary, initial);
                    local.virtualores.WorldPresets.initialize(temporary);
                    java.nio.file.Files.delete(temporary);
                } catch (java.io.IOException e) { throw new AssertionError("Could not restore test preset", e); }
            }
        }
    }

    @GameTest(template = "empty", templateNamespace = "virtualores_test", timeoutTicks = 200)
    public static void runtimeAndMixins(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RuntimeWorld runtime = VirtualOres.world(level);
        require(runtime != null, "runtime registered on the real server");
        require(new WorldSettings().enabled() && local.virtualores.OreProfile.defaults().enabled(),
                "new world profiles default to enabled");
        boolean freshRequired=Boolean.getBoolean("virtualores.requireFreshWorld");
        if(freshRequired)require(runtime.settings.enabled() && VirtualOres.enabled(level),
                "fresh dedicated world is enabled before any test activation");
        require(WorldSettings.factoryFor(false).constructor().get().enabled(), "new save without a UI profile defaults to enabled");
        require(!WorldSettings.factoryFor(true).constructor().get().enabled(), "existing save without settings stays disabled");
        var disabled=new local.virtualores.OreProfile(false,local.virtualores.OreKind.defaults());
        var disabledTag=new WorldSettings(disabled).save(new CompoundTag(),level.registryAccess());
        require(!WorldSettings.load(disabledTag,level.registryAccess()).enabled(), "saved disabled world is not auto-enabled");
        disabledTag.remove("enabled");
        require(!WorldSettings.load(disabledTag,level.registryAccess()).enabled(), "legacy missing enable flag fails closed");
        require(runtime.geology.version()==2,"fresh test worlds use filament geology v2");
        profileRoundTrips(level);
        dimensionProfiles(level);
        multipleHosts();
        surfaceDepthProfiles(level);
        worldPresetIsolation(level);
        // Isolated reusable GameTest directories may retain the explicit disabled fixture below.
        // The fresh-world verification run must already be enabled before this test-only reset.
        if(!runtime.settings.enabled())runtime.settings.setEnabled(true);
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        BlockPos target = find(runtime, origin);
        require(target != null, "found a deterministic iron deposit in loaded test terrain");
        BlockPos neighbor = target.east();
        // Prepare natural terrain BEFORE attaching an eligible ledger.
        for (BlockPos p : BlockPos.betweenClosed(target.offset(-1, -1, -1), target.offset(1, 1, 1))) {
            LevelChunk chunk = level.getChunkAt(p);
            ChunkLedger inactive = new ChunkLedger();
            chunk.setData(VirtualOres.LEDGER, inactive);
        }
        for (BlockPos p : BlockPos.betweenClosed(target.offset(-1, -1, -1), target.offset(1, 1, 1)))
            level.setBlock(p, Blocks.STONE.defaultBlockState(), 3);
        LevelChunk targetChunk = level.getChunkAt(target);
        require(level.getBlockState(target).is(Blocks.STONE), "virtual deposit starts as ordinary stone");

        // The generation mixin must suppress true ore features, not dirt/stone features.
        boolean placed = Feature.ORE.place(new OreConfiguration(new BlockMatchTest(Blocks.STONE),
                        Blocks.DIAMOND_ORE.defaultBlockState(), 8), level,
                level.getChunkSource().getGenerator(), RandomSource.create(4), target);
        require(!placed && level.getBlockState(target).is(Blocks.STONE), "OreFeature mixin cancels vanilla ores when enabled");
        // Prime the generation-only heightmap when calling a feature manually on FULL terrain.
        net.minecraft.world.level.levelgen.Heightmap.primeHeightmaps(targetChunk,
                java.util.EnumSet.of(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG));
        Feature.ORE.place(new OreConfiguration(new BlockMatchTest(Blocks.STONE),
                        Blocks.DIRT.defaultBlockState(), 8), level,
                level.getChunkSource().getGenerator(), RandomSource.create(4), target);
        level.setBlock(target, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(neighbor, Blocks.STONE.defaultBlockState(), 3);

        for (BlockPos p : BlockPos.betweenClosed(target.offset(-1, -1, -1), target.offset(1, 1, 1))) {
            LevelChunk chunk = level.getChunkAt(p);
            ChunkLedger data = new ChunkLedger(); data.eligible = true; data.minY = level.getMinBuildHeight();
            chunk.setData(VirtualOres.LEDGER, data);
        }
        // Real level.setBlock -> real LevelChunk mixin, NOT a direct call to RuntimeWorld.changed.
        level.setBlock(neighbor, Blocks.AIR.defaultBlockState(), 3);
        require(OreBlocks.ore(level.getBlockState(target)), "breaking adjacent stone materializes real ore through the mixin");
        ChunkLedger ledger = runtime.ledger(targetChunk);
        require(runtime.spent(ledger, target), "materialization is recorded as exhausted");
        for(BlockPos p:BlockPos.betweenClosed(target.offset(-1,-1,-1),target.offset(1,1,1)))
            if(!p.equals(target))require(!OreBlocks.ore(level.getBlockState(p)),"filament materializes an isolated block at "+p);
        level.setBlock(target, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(target, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(neighbor, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(neighbor, Blocks.AIR.defaultBlockState(), 3);
        require(level.getBlockState(target).is(Blocks.STONE), "replaced stone cannot regenerate ore");

        CompoundTag tag = ledger.serializeNBT(level.registryAccess());
        ChunkLedger restored = new ChunkLedger(); restored.deserializeNBT(level.registryAccess(), tag);
        targetChunk.setData(VirtualOres.LEDGER, restored);
        require(restored.eligible && runtime.spent(restored, target), "chunk NBT round-trip preserves eligibility and exhaustion");
        level.setBlock(neighbor, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(neighbor, Blocks.AIR.defaultBlockState(), 3);
        require(level.getBlockState(target).is(Blocks.STONE), "exhaustion survives ledger reload");

        // An ordinary/old chunk must never gain virtual ore merely because the world is enabled.
        ChunkLedger old = new ChunkLedger();
        targetChunk.setData(VirtualOres.LEDGER, old);
        level.setBlock(target, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(neighbor, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(neighbor, Blocks.AIR.defaultBlockState(), 3);
        require(level.getBlockState(target).is(Blocks.STONE), "non-virtual old chunks remain unchanged");

        // Simulate the pending-new-chunk finalization path, including noise-vein raw resource blocks.
        level.setBlock(neighbor, Blocks.STONE.defaultBlockState(), 3);
        BlockPos raw = target.above();
        level.setBlock(target, Blocks.IRON_ORE.defaultBlockState(), 3);
        level.setBlock(raw, Blocks.RAW_COPPER_BLOCK.defaultBlockState(), 3);
        runtime.fresh.add(targetChunk);
        runtime.tick();
        require(!OreBlocks.generatedResource(level.getBlockState(target))
                && !OreBlocks.generatedResource(level.getBlockState(raw)), "new-chunk cleanup removes ores and raw noise-vein resources");
        require(runtime.ledger(targetChunk) != null, "new-chunk finalization marks chunk eligible");

        CompoundTag incompatible = runtime.ledger(targetChunk).serializeNBT(level.registryAccess());
        incompatible.putInt("version", 999);
        ChunkLedger invalid = new ChunkLedger(); invalid.deserializeNBT(level.registryAccess(), incompatible);
        require(!invalid.eligible, "unknown geology version fails closed");

        // Exercise a REAL new-chunk event (not only manual ledger injection).
        // GameTest reuses its world directory. Choose terrain relative to the randomized test origin,
        // not a fixed chunk that a previous test run already finalized.
        BlockPos distant = origin.offset(4096, 0, 4096).atY(-32);
        LevelChunk generated = level.getChunkAt(distant);
        require(generated.hasData(VirtualOres.LEDGER), "actual new chunk event attaches persistent initialization metadata");
        ChunkLedger pending = generated.getData(VirtualOres.LEDGER);
        require(pending.pending, "new chunk is pending until post-load processing");
        CompoundTag pendingTag = pending.serializeNBT(level.registryAccess());
        ChunkLedger pendingReload = new ChunkLedger(); pendingReload.deserializeNBT(level.registryAccess(), pendingTag);
        require(pendingReload.pending && !pendingReload.eligible, "pending state survives save/reload");
        BlockPos pendingStone = distant.atY(40);
        level.setBlock(pendingStone, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(pendingStone, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(pendingStone, Blocks.STONE.defaultBlockState(), 3);
        require(runtime.spent(pending, pendingStone), "pending chunks record player replacements before initialization");
        for (int i = 0; i < 32 && runtime.ledger(generated) == null; i++) runtime.tick();
        require(runtime.ledger(generated) != null, "real generated chunk is promoted to virtual after delayed initialization");
        require(!generated.getData(VirtualOres.LEDGER).pending, "finalized chunk no longer pending");
        require(runtime.spent(runtime.ledger(generated), pendingStone), "initialization preserves preexisting exhaustion bits");
        runtime.settings.setEnabled(false);
        BlockPos disabledStone = pendingStone.above();
        level.setBlock(disabledStone, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(disabledStone, Blocks.AIR.defaultBlockState(), 3);
        require(runtime.spent(runtime.ledger(generated), disabledStone), "disabled mode still tracks replacements in virtual chunks");
        runtime.settings.setEnabled(true);

        // Commands must be registered in a real server dispatcher, including coordinate arguments.
        var commands = level.getServer().getCommands();
        var source = level.getServer().createCommandSourceStack().withLevel(level);
        commands.performPrefixedCommand(source, "vore status");
        commands.performPrefixedCommand(source, "vore probe " + target.getX() + " " + target.getY() + " " + target.getZ());
        var root=commands.getDispatcher().getRoot().getChild("vore");
        require(root!=null && root.getChild("show")!=null, "diagnostic commands are registered in real Minecraft");
        require(root.getChild("enable")==null && root.getChild("disable")==null,
                "test enable and disable commands are absent from the real dispatcher");

        naturalExposure(runtime,target);
        runtime.settings.setEnabled(false);
        require(!VirtualOres.enabled(level), "disable immediately stops worldgen suppression");
        helper.succeed();
    }

    private static void naturalExposure(RuntimeWorld runtime,BlockPos target) {
        ServerLevel level=runtime.level;
        LevelChunk chunk=level.getChunkAt(target);
        RuntimeWorld isolated=new RuntimeWorld(level);
        int loaded=level.getChunkSource().getLoadedChunksCount();
        // Synthetic generated terrain: construct it before attaching pending metadata.
        for(var opening:java.util.List.of(Blocks.AIR,Blocks.CAVE_AIR,Blocks.WATER)) {
            for(var direction:java.util.List.of(net.minecraft.core.Direction.EAST,net.minecraft.core.Direction.UP,net.minecraft.core.Direction.DOWN)) {
            prepareNatural(level,target);
            level.setBlock(target.relative(direction),opening.defaultBlockState(),3);
            ChunkLedger pending=new ChunkLedger();pending.pending=true;pending.minY=level.getMinBuildHeight();
            chunk.setData(VirtualOres.LEDGER,pending);
            isolated.fresh.add(chunk);isolated.tick();
            require(OreBlocks.ore(level.getBlockState(target)),"initial natural exposure materializes ore beside "+opening+" "+direction);
            require(runtime.spent(runtime.ledger(chunk),target),"natural exposure persists exhaustion beside "+opening+" "+direction);
            }
        }
        var tag=runtime.ledger(chunk).serializeNBT(level.registryAccess());
        var restored=new ChunkLedger();restored.deserializeNBT(level.registryAccess(),tag);
        require(restored.naturalExposure,"natural exposure opt-in survives chunk NBT");
        tag.remove("natural_exposure");restored.deserializeNBT(level.registryAccess(),tag);
        require(!restored.naturalExposure,"old chunk NBT never opts into natural rescans");

        prepareNatural(level,target);
        ChunkLedger pending=new ChunkLedger();pending.pending=true;pending.minY=level.getMinBuildHeight();
        chunk.setData(VirtualOres.LEDGER,pending);
        level.setBlock(target.east(),Blocks.AIR.defaultBlockState(),3);
        require(runtime.spent(pending,target.east()),"pending player opening is tracked");
        isolated.fresh.add(chunk);isolated.tick();
        require(level.getBlockState(target).is(Blocks.STONE),"pending player-created air is not treated as natural air");

        prepareNatural(level,target);
        level.setBlock(target.east(),Blocks.AIR.defaultBlockState(),3);
        pending=new ChunkLedger();pending.pending=true;pending.minY=level.getMinBuildHeight();
        chunk.setData(VirtualOres.LEDGER,pending);
        level.setBlock(target,Blocks.AIR.defaultBlockState(),3);
        level.setBlock(target,Blocks.STONE.defaultBlockState(),3);
        isolated.fresh.add(chunk);isolated.tick();
        require(level.getBlockState(target).is(Blocks.STONE),"natural scan never regenerates a spent or replaced host");

        prepareNatural(level,target);
        level.setBlock(target.east(),Blocks.AIR.defaultBlockState(),3);
        var old=new ChunkLedger();old.eligible=true;old.minY=level.getMinBuildHeight();chunk.setData(VirtualOres.LEDGER,old);
        isolated.fresh.add(chunk);isolated.borderChecks.add(chunk);isolated.tick();
        require(level.getBlockState(target).is(Blocks.STONE) && !old.naturalExposure,"old eligible terrain is not retroactively exposed");
        require(level.getChunkSource().getLoadedChunksCount()==loaded,"natural exposure never loads or generates neighboring chunks");
        naturalBorder(runtime,target);
    }

    private static void naturalBorder(RuntimeWorld runtime,BlockPos origin) {
        var level=runtime.level;
        var chunk=level.getChunkAt(origin);
        RuntimeWorld isolated;
        var store=level.getDataStorage();
        var fixture=OreKind.IRON.configured(true,-60,192,1,12,12,OreKind.IRON.hostId);
        store.set(WorldSettings.FILE,new WorldSettings(new local.virtualores.OreProfile(true,java.util.List.of(fixture))));
        try {isolated=new RuntimeWorld(level);} finally {store.set(WorldSettings.FILE,runtime.settings);}
        BlockPos target=null;
        int x=chunk.getPos().getMaxBlockX();
        for(int y=-60;y<=192 && target==null;y++)
            for(int z=chunk.getPos().getMinBlockZ()+2;z<=chunk.getPos().getMaxBlockZ()-2;z++)
                if(isolated.geology.oreAt(x,y,z)!=null) {target=new BlockPos(x,y,z);break;}
        require(target!=null,"found deterministic boundary ore fixture");
        var neighbor=level.getChunkAt(target.east());
        var neighborData=new ChunkLedger();neighborData.eligible=true;neighborData.naturalExposure=true;neighborData.minY=level.getMinBuildHeight();
        neighbor.setData(VirtualOres.LEDGER,new ChunkLedger());
        prepareNatural(level,target);
        level.setBlock(target.east(),Blocks.AIR.defaultBlockState(),3);
        neighbor.setData(VirtualOres.LEDGER,neighborData);
        var data=new ChunkLedger();data.eligible=true;data.naturalExposure=true;data.minY=level.getMinBuildHeight();
        chunk.setData(VirtualOres.LEDGER,data);
        int loaded=level.getChunkSource().getLoadedChunksCount();
        // An old/untracked neighbor may contain player-created air, so never trust it.
        neighbor.setData(VirtualOres.LEDGER,new ChunkLedger());
        isolated.borderChecks.add(neighbor);isolated.tick();
        require(level.getBlockState(target).is(Blocks.STONE),"old untracked neighbor air is not treated as a natural opening");
        neighbor.setData(VirtualOres.LEDGER,neighborData);
        // Same path as a neighbor loading after our chunk was initialized, also after save/reload.
        isolated.borderChecks.add(neighbor);isolated.tick();
        require(OreBlocks.ore(level.getBlockState(target)),"late neighbor load reveals ore across the chunk boundary");
        long count=isolated.revealed;
        level.setBlock(target,Blocks.AIR.defaultBlockState(),3);
        level.setBlock(target,Blocks.STONE.defaultBlockState(),3);
        isolated.borderChecks.add(neighbor);isolated.tick();
        require(level.getBlockState(target).is(Blocks.STONE) && count==isolated.revealed,"boundary reload cannot regenerate exhausted ore");
        require(level.getChunkSource().getLoadedChunksCount()==loaded,"boundary checks never load chunks");
    }

    private static void prepareNatural(ServerLevel level,BlockPos target) {
        level.getChunkAt(target).setData(VirtualOres.LEDGER,new ChunkLedger());
        for(BlockPos pos:BlockPos.betweenClosed(target.offset(-1,-1,-1),target.offset(1,1,1)))
            level.setBlock(pos,Blocks.STONE.defaultBlockState(),3);
    }

    private static void surfaceDepthProfiles(ServerLevel level) {
        TerrainSurfaceChecks.run();
        var ore=OreKind.IRON.withDepth(12.5,87.5);
        var profile=new local.virtualores.OreProfile(true,java.util.List.of(ore));
        var restored=local.virtualores.OreProfile.load(profile.save()).rules().getFirst();
        require(restored.surfaceRelative && restored.minDepth==12.5 && restored.maxDepth==87.5,
                "percentage depth mode and range survive NBT");
        var old=profile.save();old.putInt("profile_version",4);
        var migrated=local.virtualores.OreProfile.load(old).rules().getFirst();
        require(!migrated.surfaceRelative && migrated.minY==ore.minY && migrated.maxY==ore.maxY,
                "v4 profiles retain absolute Y even with injected depth fields");
        var invalid=profile.save();invalid.getList("rules",10).getCompound(0).putString("height_mode","unknown");
        boolean rejected=false;try{local.virtualores.OreProfile.load(invalid);}catch(IllegalArgumentException e){rejected=true;}
        require(rejected,"unknown height mode fails closed");
        invalid=profile.save();invalid.getList("rules",10).getCompound(0).putDouble("max_depth",101);
        rejected=false;try{local.virtualores.OreProfile.load(invalid);}catch(IllegalArgumentException e){rejected=true;}
        require(rejected,"invalid saved percentage fails closed");
        var generator=level.getChunkSource().getGenerator();
        var random=level.getChunkSource().randomState();
        int loaded=level.getChunkSource().getLoadedChunksCount();
        var a=local.virtualores.TerrainSurface.create(generator,random,level,level.dimensionType().hasCeiling());
        var b=local.virtualores.TerrainSurface.create(generator,random,
                net.minecraft.world.level.LevelHeightAccessor.create(level.getMinBuildHeight(),level.getHeight()),level.dimensionType().hasCeiling());
        for(int x:new int[]{-129,0,129,29999999}) {
            int surface=a.surfaceY(x,12345);
            require(surface==b.surfaceY(x,12345) && a.atDepth(x,12345,100)==level.getMinBuildHeight(),
                    "server and preview height accessors agree without chunks at x="+x);
        }
        require(loaded==level.getChunkSource().getLoadedChunksCount(),"surface calculation never loads chunks");
        var nether=level.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        var ng=nether.getChunkSource().getGenerator();
        var nd=local.virtualores.TerrainSurface.create(ng,nether.getChunkSource().randomState(),nether,true);
        int[] seen={0};
        for(int x:new int[]{0,16,64,128}) {
            int surface=nd.surfaceY(x,0);
            if(surface<nether.getMinBuildHeight())continue;
            seen[0]++;
            var column=ng.getBaseColumn(x,0,nether,nether.getChunkSource().randomState());
            require(surface<ng.getMinY()+ng.getGenDepth()-1 && !column.getBlock(surface).isAir()
                    && column.getBlock(surface).getFluidState().isEmpty(),"Nether depth uses solid cave floor below roof at x="+x);
        }
        require(seen[0]>0,"Nether surface fixtures contain a cave floor");
        var oldDefaults=new local.virtualores.OreProfile(true,OreKind.defaults().stream().map(o->o.relativeTo(64,-64)).toList());
        var oldReloaded=local.virtualores.OreProfile.load(oldDefaults.save());
        require(oldReloaded.save().equals(oldDefaults.save())
                && oldReloaded.rules().getLast().chance==.85 && oldReloaded.rules().getLast().maxRadius==4.8,
                "saved v2 density remains unchanged after new default balance");
        require(!oldReloaded.save().equals(local.virtualores.OreProfile.defaults().save()),"new defaults do not overwrite saved v2 rules");
        require(local.virtualores.OreProfile.defaults().rules().stream().allMatch(o->o.surfaceRelative),
                "new worlds default to surface depth");
        require(WorldSettings.factoryFor(true).constructor().get().profile().rules().stream().noneMatch(o->o.surfaceRelative),
                "initialized saves without settings retain absolute disabled fallback");
    }

    private static void multipleHosts() {
        var ruby=OreKind.custom("virtualores_test:injected_nether_ore","Ruby fixture")
                .configured(true,0,128,.35,2,3,"minecraft:netherrack,minecraft:soul_soil")
                .inDimension("minecraft:the_nether");
        var debris=OreKind.custom("minecraft:ancient_debris","Debris")
                .configured(true,0,128,.35,2,3,"#minecraft:base_stone_nether,minecraft:sculk")
                .inDimension("minecraft:the_nether");
        var profile=new local.virtualores.OreProfile(true,java.util.List.of(ruby,debris));
        var loaded=local.virtualores.OreProfile.load(profile.save());
        require(loaded.rules().getFirst().hostId.equals(ruby.hostId) && loaded.rules().getLast().hostId.equals(debris.hostId),
                "multi-host block sets and Nether group survive profile NBT");
        var palette=new OreBlocks.Palette(loaded);
        var r=loaded.rules().getFirst();var d=loaded.rules().getLast();
        require(palette.host(r,Blocks.NETHERRACK.defaultBlockState()) && palette.host(r,Blocks.SOUL_SOIL.defaultBlockState())
                && !palette.host(r,Blocks.SCULK.defaultBlockState()) && !palette.host(r,Blocks.STONE.defaultBlockState()),
                "ruby accepts netherrack and soul soil without broadening to unrelated hosts");
        for(var block:java.util.List.of(Blocks.NETHERRACK,Blocks.BASALT,Blocks.BLACKSTONE,Blocks.SCULK))
            require(palette.host(d,block.defaultBlockState()),"debris accepts original Nether group plus injected sculk: "+block);
        require(!palette.host(d,Blocks.STONE.defaultBlockState()) && !palette.host(d,Blocks.SOUL_SOIL.defaultBlockState()),
                "debris union excludes Overworld stone and soul soil");
        require(palette.replacement(Blocks.ANCIENT_DEBRIS.defaultBlockState(),40).is(Blocks.NETHERRACK)
                && palette.replacement(OreBlocks.requireBlock(r.blockId).defaultBlockState(),40).is(Blocks.NETHERRACK),
                "multi-host cleanup has a stable valid Nether representative, never Overworld stone");
        var exact=OreKind.custom("minecraft:emerald_block","Explicit").configured(true,0,64,.3,2,3,"minecraft:soul_soil");
        require(new OreBlocks.Palette(new local.virtualores.OreProfile(true,java.util.List.of(exact)))
                .replacement(Blocks.EMERALD_BLOCK.defaultBlockState(),20).is(Blocks.SOUL_SOIL),
                "single explicit host still restores exactly");
        for(String invalid:java.util.List.of("minecraft:netherrack,",",minecraft:soul_soil","minecraft:netherrack,missing:no_block",
                "minecraft:netherrack,minecraft:air","#minecraft:unknown_host_group")) {
            boolean rejected=false;
            try {new OreBlocks.Palette(new local.virtualores.OreProfile(true,java.util.List.of(
                    ruby.configured(true,0,128,.3,2,3,invalid))));}
            catch(IllegalArgumentException expected) {rejected=true;}
            require(rejected,"invalid multi-host fails closed: "+invalid);
        }
    }

    private static void profileRoundTrips(ServerLevel level) {
        var custom = OreKind.custom("minecraft:emerald_block", "Manual test").configured(true,-44,24,.6,2,4,"minecraft:andesite");
        var off = OreKind.GOLD.configured(false,-60,32,.4,2,3,"#minecraft:base_stone_overworld");
        var profile = new local.virtualores.OreProfile(true,java.util.List.of(custom,off));
        var restored = local.virtualores.OreProfile.load(profile.save());
        require(restored.enabled() && restored.rules().size()==2 && !restored.rules().get(1).enabled,
                "custom profile persists order, enabled flags and disabled rules");
        require(restored.geologyVersion()==2,"new profiles preserve filament algorithm");
        CompoundTag v2=profile.save();v2.putInt("profile_version",2);v2.remove("geology_version");
        var migrated=local.virtualores.OreProfile.load(v2);
        require(migrated.geologyVersion()==1,"0.2 profiles retain ellipsoid algorithm");
        require(local.virtualores.OreProfile.load(migrated.save()).geologyVersion()==1,"resaving legacy profile keeps its algorithm");
        OreKind loaded=restored.rules().getFirst();
        require(loaded.blockId.equals(custom.blockId) && loaded.hostId.equals(custom.hostId)
                        && loaded.minY==custom.minY && loaded.maxY==custom.maxY && loaded.salt==custom.salt,
                "custom block, host, height and stable salt survive NBT");
        var palette=new OreBlocks.Palette(restored);
        require(palette.ore(Blocks.EMERALD_BLOCK.defaultBlockState()) && !palette.ore(Blocks.GOLD_ORE.defaultBlockState()),
                "palette selects manual ore but never strips disabled ore");
        require(palette.host(loaded,Blocks.ANDESITE.defaultBlockState()) && !palette.host(loaded,Blocks.STONE.defaultBlockState())
                        && palette.replacement(Blocks.EMERALD_BLOCK.defaultBlockState(),-20).is(Blocks.ANDESITE),
                "custom hosts and cleanup replacement are exact");
        var saved=new WorldSettings(profile).save(new CompoundTag(),level.registryAccess());
        require(WorldSettings.load(saved,level.registryAccess()).enabled(),"world profile starts enabled after save/load");
        CompoundTag legacy=new CompoundTag();legacy.putInt("version",1);legacy.putBoolean("enabled",true);
        require(WorldSettings.load(legacy,level.registryAccess()).profile().rules().getFirst()==OreKind.DIAMOND,
                "v1 worlds use original constants without migration");
        require(WorldSettings.load(legacy,level.registryAccess()).profile().geologyVersion()==1,"bare v1 settings keep exact legacy map");
        require(saved.getInt("version")==1,"SavedData envelope remains v1 independently of algorithm");
        saved.put("profile",v2);
        require(WorldSettings.load(saved,level.registryAccess()).profile().geologyVersion()==1,"world loader migrates old profile without changing geology");
        CompoundTag invalid=profile.save();invalid.putInt("profile_version",999);
        boolean rejected=false;try{local.virtualores.OreProfile.load(invalid);}catch(IllegalArgumentException e){rejected=true;}
        require(rejected,"unknown profile version is rejected");
        boolean duplicate=false;try{new local.virtualores.OreProfile(true,java.util.List.of(custom,custom));}
        catch(IllegalArgumentException e){duplicate=true;}
        require(duplicate,"duplicate rules are rejected");
        try {
            java.nio.file.Path folder=java.nio.file.Files.createTempDirectory(level.getServer().getServerDirectory(),"profile-test-");
            local.virtualores.WorldProfileIO.writeNewWorld(folder,profile);
            CompoundTag disk=net.minecraft.nbt.NbtIo.readCompressed(folder.resolve("data/virtualores_settings.dat"),net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            require(WorldSettings.load(disk.getCompound("data"),level.registryAccess()).profile().rules().getFirst().blockId.equals(custom.blockId),
                    "pre-creation handoff writes actual Minecraft SavedData envelope");
            boolean overwrite=false;try{local.virtualores.WorldProfileIO.writeNewWorld(folder,profile);}catch(java.io.IOException e){overwrite=true;}
            require(overwrite,"creation handoff refuses existing profile overwrite");
            java.nio.file.Files.delete(folder.resolve("data/virtualores_settings.dat"));
            java.nio.file.Files.delete(folder.resolve("data"));java.nio.file.Files.delete(folder);
        } catch(java.io.IOException e){throw new AssertionError(e);}
    }

    private static void dimensionProfiles(ServerLevel level) {
        var nether=level.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        require(nether!=null,"Nether loaded on real server");
        RuntimeWorld original=VirtualOres.world(level);
        var overworldOre=OreKind.custom("minecraft:diamond_ore","OW diamond");
        var netherOre=OreKind.custom("minecraft:diamond_ore","Nether diamond")
                .configured(true,0,120,.8,2,4,"minecraft:netherrack").inDimension("minecraft:the_nether");
        var profile=new local.virtualores.OreProfile(true,java.util.List.of(overworldOre,netherOre));
        var restored=local.virtualores.OreProfile.load(profile.save());
        require(restored.rulesFor("minecraft:overworld").size()==1 && restored.rulesFor("minecraft:the_nether").size()==1
                && restored.rulesFor("minecraft:the_end").isEmpty(),"same block/rule ID is independent per dimension in NBT");
        CompoundTag old=profile.save();old.putInt("profile_version",3);
        // A real v3 profile has unique IDs and no dimension fields; never migrate it into other dimensions.
        var v3=new local.virtualores.OreProfile(true,java.util.List.of(overworldOre)).save();
        v3.putInt("profile_version",3);
        var migrated=local.virtualores.OreProfile.load(v3);
        require(migrated.geologyVersion()==2 && migrated.rulesFor("minecraft:the_nether").isEmpty()
                && migrated.rulesFor(OreKind.OVERWORLD).size()==1,"v3 migration preserves algorithm and Overworld-only scope");
        var store=level.getDataStorage();
        store.set(WorldSettings.FILE,new WorldSettings(restored));
        try {
            RuntimeWorld ow=new RuntimeWorld(level),ne=new RuntimeWorld(nether);
            require(ow.settings==ne.settings && ow.geology.ores().size()==1 && ne.geology.ores().size()==1,
                    "dimensions share save enable switch but isolate runtime ore lists");
            require(ne.palette.host(ne.geology.ores().getFirst(),Blocks.NETHERRACK.defaultBlockState())
                    && !ne.palette.anyHost(Blocks.STONE.defaultBlockState()),"Nether runtime uses only its own host palette");
            ne.settings.setEnabled(false);
            require(!ow.settings.enabled(),"disable is shared across dimensions");
        } finally {store.set(WorldSettings.FILE,original.settings);}
        require(VirtualOres.world(nether)!=null && !VirtualOres.world(nether).configured(),
                "old/default profiles do not activate unconfigured dimensions");
    }

    private static BlockPos find(RuntimeWorld runtime, BlockPos origin) {
        OreKind iron=runtime.geology.ores().stream().filter(o -> o.id.equals("iron")).findFirst().orElseThrow();
        for (Geology.Vein vein : runtime.geology.candidates(iron,
                origin.getX() - 48, runtime.geology.minimumY(iron), origin.getZ() - 48, origin.getX() + 48, runtime.geology.maximumY(iron), origin.getZ() + 48)) {
            BlockPos p = BlockPos.containing(vein.x(), vein.y(), vein.z());
            if (p.getY()<runtime.level.getMinBuildHeight()+1 || p.getY()>=runtime.level.getMaxBuildHeight()-1) continue;
            if ((p.getX()&15)<2 || (p.getX()&15)>13 || (p.getZ()&15)<2 || (p.getZ()&15)>13) continue;
            if (runtime.loadedChunk(p) != null && runtime.loadedChunk(p.east()) != null
                    && runtime.geology.oreAt(p.getX(), p.getY(), p.getZ()) == iron) return p;
        }
        return null;
    }
}
