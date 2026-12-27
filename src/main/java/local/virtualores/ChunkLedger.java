package local.virtualores;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.common.util.INBTSerializable;

/** Saved with the chunk, not in a growing global world map. */
public final class ChunkLedger implements INBTSerializable<CompoundTag> {
    public boolean eligible;
    public boolean pending;
    /** Only chunks initialized with natural exposure opt in; old chunks are never rescanned. */
    public boolean naturalExposure;
    public int minY;
    public SpentMask spent = new SpentMask();

    @Override public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("version", Geology.STORAGE_VERSION);
        tag.putBoolean("eligible", eligible);
        tag.putBoolean("pending", pending);
        tag.putBoolean("natural_exposure", naturalExposure);
        tag.putInt("min_y", minY);
        tag.putLongArray("spent", spent.words());
        return tag;
    }

    @Override public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        // Fail closed on incompatible geology, never regenerate exhausted ore under new rules.
        eligible = tag.getInt("version") == Geology.STORAGE_VERSION && tag.getBoolean("eligible");
        pending = tag.getInt("version") == Geology.STORAGE_VERSION && tag.getBoolean("pending");
        naturalExposure = eligible && tag.getBoolean("natural_exposure");
        minY = tag.getInt("min_y");
        spent = new SpentMask(tag.getLongArray("spent"));
    }
}
