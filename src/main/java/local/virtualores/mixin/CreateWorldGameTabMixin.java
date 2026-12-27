package local.virtualores.mixin;

import local.virtualores.client.CreationSetup;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keep the entry in the vanilla Game tab's flow, not in screen-relative coordinates. */
@Mixin(targets = "net.minecraft.client.gui.screens.worldselection.CreateWorldScreen$GameTab", remap = false)
public abstract class CreateWorldGameTabMixin {
    @Unique private GridLayout.RowHelper virtualores$rows;

    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/layouts/GridLayout;createRowHelper(I)Lnet/minecraft/client/gui/layouts/GridLayout$RowHelper;"),
            remap = false)
    private GridLayout.RowHelper virtualores$captureRows(GridLayout grid, int columns) {
        return virtualores$rows = grid.createRowHelper(columns);
    }

    @Inject(method = "<init>", at = @At("RETURN"), remap = false)
    private void virtualores$appendButton(CreateWorldScreen screen, CallbackInfo ci) {
        CreationSetup.addButton(screen, virtualores$rows);
    }
}
