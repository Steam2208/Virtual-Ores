package local.virtualores;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

/** New worlds start enabled; persisted switches and legacy geology are never overridden. */
public final class WorldSettings extends SavedData {
    public static final String FILE = "virtualores_settings";
    /** A missing profile in an already initialized save is not permission to convert that save. */
    public static Factory<WorldSettings> factoryFor(boolean initialized) {
        return new Factory<>(() -> new WorldSettings(initialized
                ? new OreProfile(false, OreKind.defaults()) : OreProfile.defaults()), WorldSettings::load);
    }
    private volatile boolean enabled;
    private OreProfile profile = OreProfile.defaults();
    private boolean valid = true;

    public WorldSettings() { this(OreProfile.defaults()); }
    public WorldSettings(OreProfile profile) { this.profile = profile; enabled = profile.enabled(); setDirty(); }
    public OreProfile profile() { return profile; }
    public boolean enabled() { return enabled && valid; }
    public void setEnabled(boolean value) {
        if (value && !valid) throw new IllegalStateException("Invalid saved ore profile; cannot enable");
        enabled = value; setDirty();
    }
    public static WorldSettings load(CompoundTag tag, HolderLookup.Provider provider) {
        WorldSettings state = new WorldSettings();
        if (tag.getInt("version") != Geology.STORAGE_VERSION)
            throw new IllegalStateException("Unknown Virtual Ores save version; refusing to change this world");
        state.profile = new OreProfile(false,OreKind.defaults(),1);
        if (tag.contains("profile")) {
            try { state.profile = OreProfile.load(tag.getCompound("profile")); }
            catch (RuntimeException e) {
                throw new IllegalStateException("Cannot read Virtual Ores profile. Restore its backup before opening this world.", e);
            }
        }
        state.enabled = tag.getBoolean("enabled");
        return state;
    }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        tag.putInt("version", Geology.STORAGE_VERSION);
        tag.putBoolean("enabled", enabled());
        tag.put("profile", profile.save());
        return tag;
    }
}
