package local.virtualores.mixin;

import java.util.Optional;
import local.virtualores.WorldProfileIO;
import local.virtualores.client.CreationSetup;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CreateWorldScreen.class, remap = false)
public abstract class CreateWorldScreenMixin {
    @Inject(method = "createNewWorldDirectory", at = @At("RETURN"), cancellable = true, remap = false)
    private void virtualores$writeProfile(CallbackInfoReturnable<Optional<LevelStorageSource.LevelStorageAccess>> cir) {
        if (cir.getReturnValue().isEmpty()) return;
        CreateWorldScreen screen = (CreateWorldScreen) (Object) this;
        var storage = cir.getReturnValue().get();
        try {
            WorldProfileIO.writeNewWorld(storage.getLevelPath(LevelResource.ROOT), CreationSetup.profile(screen));
        } catch (Exception e) {
            local.virtualores.VirtualOres.LOG.error("Cannot save world ore profile; world creation stopped", e);
            try { storage.close(); } catch (Exception ignored) {}
            cir.setReturnValue(Optional.empty());
            Minecraft.getInstance().setScreen(new AlertScreen(() -> Minecraft.getInstance().setScreen(screen),
                    Component.literal("Мир не создан"), Component.literal("Не удалось сохранить профиль руд: " + e.getMessage())));
        }
    }
}
