package local.virtualores.mixin;

import local.virtualores.OreBlocks;
import local.virtualores.VirtualOres;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.feature.ScatteredOreFeature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = {OreFeature.class, ScatteredOreFeature.class}, remap = false)
public abstract class OreFeatureMixin {
    @Inject(method = "place", at = @At("HEAD"), cancellable = true, remap = false)
    private void virtualores$skip(FeaturePlaceContext<OreConfiguration> context, CallbackInfoReturnable<Boolean> cir) {
        if (!VirtualOres.enabled(context.level().getLevel())) return;
        var world = VirtualOres.world(context.level().getLevel());
        // Mixed features are left intact: finalization removes only selected outputs.
        // Never cancel dirt/gravel or another unselected ore sharing a feature.
        if (!context.config().targetStates.isEmpty()
                && context.config().targetStates.stream().allMatch(t -> world.palette.ore(t.state)))
            cir.setReturnValue(false);
    }
}
