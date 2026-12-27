package local.virtualores.mixin;

import local.virtualores.RuntimeWorld;
import local.virtualores.VirtualOres;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = LevelChunk.class, remap = false)
public abstract class LevelChunkMixin {
    @Inject(method = "setBlockState", at = @At("RETURN"), remap = false)
    private void virtualores$changed(BlockPos pos, BlockState state, boolean moving,
                                     CallbackInfoReturnable<BlockState> cir) {
        LevelChunk chunk = (LevelChunk) (Object) this;
        if (chunk.getLevel() instanceof ServerLevel level) {
            RuntimeWorld runtime = VirtualOres.world(level);
            if (runtime != null) runtime.changed(chunk, pos, cir.getReturnValue(), state);
        }
    }
}
