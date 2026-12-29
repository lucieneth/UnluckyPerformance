package unlucky.performance.mixin;

import net.minecraft.client.multiplayer.ClientChunkCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.performance.render.cache.NearbyLight;

/** Chunks that go away take their blocks with them. */
@Mixin(ClientChunkCache.class)
public abstract class ClientChunkCacheMixin {
	@Inject(method = {"drop", "updateViewRadius", "updateViewCenter"}, at = @At("RETURN"))
	private void unlucky$chunksGone(CallbackInfo ci) {
		NearbyLight.changed();
	}
}
