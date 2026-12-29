package unlucky.performance.mixin;

import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.performance.render.cache.NearbyLight;

/** Computed light becomes visible only here. The server's worlds have storages of their own. */
@Mixin(LayerLightSectionStorage.class)
public abstract class LightStorageMixin {
	@Shadow @Final protected LightChunkGetter chunkSource;
	@Shadow @Final protected LongSet changedSections;

	@Inject(method = "swapSectionMap", at = @At("HEAD"))
	private void unlucky$lightChanged(CallbackInfo ci) {
		if (!changedSections.isEmpty() && chunkSource instanceof ClientChunkCache) NearbyLight.changed();
	}
}
