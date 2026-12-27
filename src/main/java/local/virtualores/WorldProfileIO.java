package local.virtualores;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;

/** Synchronous handoff, before the integrated server can generate its first chunk. */
public final class WorldProfileIO {
    private WorldProfileIO() {}
    public static void writeNewWorld(Path world, OreProfile profile) throws IOException {
        Path data = world.resolve("data");
        Files.createDirectories(data);
        Path target = data.resolve(WorldSettings.FILE + ".dat");
        if (Files.exists(target)) throw new IOException("Refusing to overwrite existing world profile");
        CompoundTag root = new CompoundTag();
        root.put("data", new WorldSettings(profile).save(new CompoundTag(), null));
        NbtUtils.addCurrentDataVersion(root);
        Path temporary = Files.createTempFile(data, "virtualores-", ".tmp");
        try {
            NbtIo.writeCompressed(root, temporary);
            // No REPLACE_EXISTING: a creation screen must never overwrite a world's profile.
            Files.move(temporary, target);
        } finally { Files.deleteIfExists(temporary); }
    }
}
