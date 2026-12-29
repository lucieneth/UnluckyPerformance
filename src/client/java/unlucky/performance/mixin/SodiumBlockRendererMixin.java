package unlucky.performance.mixin;

import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.performance.render.cache.SodiumSlice;

/** GeometryCache: remembers the world copy a section is built from, see {@link SodiumMeshingTaskMixin}. */
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer")
public abstract class SodiumBlockRendererMixin implements SodiumSlice {
	@Unique
	private BlockGetter unlucky$slice;

	@Override
	public BlockGetter unlucky$slice() {
		return unlucky$slice;
	}

	@Inject(method = "prepare", at = @At("HEAD"), remap = false, require = 0)
	private void unlucky$rememberSlice(@Coerce Object buffers, @Coerce BlockGetter slice, @Coerce Object collector,
			CallbackInfo ci) {
		unlucky$slice = slice;
	}

	@Inject(method = "release", at = @At("HEAD"), remap = false, require = 0)
	private void unlucky$forgetSlice(CallbackInfo ci) {
		unlucky$slice = null;
	}
}
