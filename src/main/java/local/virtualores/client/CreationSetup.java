package local.virtualores.client;

import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import local.virtualores.OreProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.network.chat.Component;

public final class CreationSetup {
    private static final Map<CreateWorldScreen, OreProfile> PROFILES = new WeakHashMap<>();
    private record TerrainKey(net.minecraft.world.level.dimension.LevelStem stem,
                              net.minecraft.core.RegistryAccess registries,long seed) {}
    private static final Map<CreateWorldScreen,Map<TerrainKey,local.virtualores.DepthHeight>> TERRAIN=new WeakHashMap<>();
    static local.virtualores.DepthHeight terrain(CreateWorldScreen screen,net.minecraft.world.level.dimension.LevelStem stem,
                                                net.minecraft.core.RegistryAccess registries,long seed) {
        var cache=TERRAIN.computeIfAbsent(screen,key -> new java.util.LinkedHashMap<>(8,.75f,true) {
            @Override protected boolean removeEldestEntry(Map.Entry<TerrainKey,local.virtualores.DepthHeight> e) { return size()>8; }
        });
        return cache.computeIfAbsent(new TerrainKey(stem,registries,seed),key -> {
            var generator=stem.generator();
            var settings=generator instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator noise
                    ? noise.generatorSettings().value() : net.minecraft.world.level.levelgen.NoiseGeneratorSettings.dummy();
            var random=net.minecraft.world.level.levelgen.RandomState.create(settings,registries.lookupOrThrow(
                    net.minecraft.core.registries.Registries.NOISE),seed);
            var type=stem.type().value();
            return local.virtualores.TerrainSurface.create(generator,random,
                    net.minecraft.world.level.LevelHeightAccessor.create(type.minY(),type.height()),type.hasCeiling());
        });
    }
    public static OreProfile profile(CreateWorldScreen screen) {
        return PROFILES.computeIfAbsent(screen, key -> local.virtualores.WorldPresets.defaults());
    }
    public static void save(CreateWorldScreen screen, OreProfile profile) { PROFILES.put(screen, profile); }

    /** Append to the game's own row helper, inheriting its spacing and tab lifecycle. */
    public static void addButton(CreateWorldScreen screen, GridLayout.RowHelper rows) {
        var widgets = new ArrayList<AbstractWidget>();
        rows.getGrid().visitWidgets(widgets::add);
        AbstractWidget previous = widgets.getLast();
        rows.addChild(Button.builder(Component.literal("Виртуальные руды…"),
                        b -> Minecraft.getInstance().setScreen(new OreSetupScreen(screen)))
                .size(previous.getWidth(), previous.getHeight()).build());
    }
}
