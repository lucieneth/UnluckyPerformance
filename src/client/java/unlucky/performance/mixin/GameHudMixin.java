package unlucky.performance.mixin;

import unlucky.performance.UnluckyPerformance;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.performance.feature.FrameSaver;

/**
 * FrameSaver: everything from the hotbar to the player list comes from a texture that is redrawn
 * at the HUD's refresh rate. The crosshair inverts the world behind it and the camera overlays
 * follow the camera, so both stay as they are.
 *
 * <p>The priority puts these wrappers around Fabric's, so other mods' HUD parts follow along.
 */
@Mixin(value = Hud.class, priority = 1500)
public class GameHudMixin {
	private static final String EXTRACT = "extractRenderState";

	/** Where this frame's HUD goes; null while the stored picture is good. */
	@Unique
	private GuiGraphicsExtractor unlucky$into;

	/** With the HUD hidden the hotbar is never reached, and the rest draws directly. */
	@Inject(method = EXTRACT, at = @At("HEAD"))
	private void unlucky$direct(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		unlucky$into = graphics;
	}

	@WrapOperation(method = EXTRACT, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/Hud;extractHotbarAndDecorations(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"))
	private void unlucky$first(Hud hud, GuiGraphicsExtractor graphics, Operation<Void> original) {
		unlucky$into = UnluckyPerformance.GAME_HUD.begin(graphics, FrameSaver.storesHud());
		unlucky$rest(hud, graphics, original);
	}

	@WrapOperation(method = EXTRACT, at = {
			@At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractEffects(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"),
			@At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractBossOverlay(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"),
			@At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractSleepOverlay(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"),
			@At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractDemoOverlay(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"),
			@At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractScoreboardSidebar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"),
			@At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractOverlayMessage(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"),
			@At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractTitle(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"),
			@At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractChat(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V")})
	private void unlucky$rest(Hud hud, GuiGraphicsExtractor graphics, Operation<Void> original) {
		if (unlucky$into != null) original.call(hud, unlucky$into);
	}

	@WrapOperation(method = EXTRACT, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"))
	private void unlucky$last(PlayerTabOverlay list, GuiGraphicsExtractor graphics, Operation<Void> original) {
		if (unlucky$into != null) original.call(list, unlucky$into);
		unlucky$into = null;
	}
}
