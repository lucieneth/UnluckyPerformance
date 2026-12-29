package unlucky.performance.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.performance.UnluckyPerformance;
import unlucky.performance.render.cache.HeldWorld;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
	/** Lighting and the GUI lightmap are set up by now, and the main GUI has not sampled the texture yet. */
	@Inject(method = "render", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V"))
	private void unlucky$drawHudCache(CallbackInfo ci) {
		UnluckyPerformance.GAME_HUD.drawPending();
	}

	@Inject(method = "close", at = @At("HEAD"))
	private void unlucky$closeCaches(CallbackInfo ci) {
		HeldWorld.close();
		UnluckyPerformance.GAME_HUD.close();
	}
}
