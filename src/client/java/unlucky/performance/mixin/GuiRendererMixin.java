package unlucky.performance.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import unlucky.performance.hud.HudCache;

@Mixin(GuiRenderer.class)
public class GuiRendererMixin {
	/** The HUD cache runs this renderer into its own texture. */
	@ModifyExpressionValue(method = "draw", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/GameRenderer;mainRenderTarget()Lcom/mojang/blaze3d/pipeline/RenderTarget;"))
	private RenderTarget unlucky$hudCacheTarget(RenderTarget original) {
		return HudCache.redirect(original);
	}
}
