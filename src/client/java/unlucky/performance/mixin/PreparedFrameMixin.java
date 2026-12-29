package unlucky.performance.mixin;

import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.oit.OitStage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unlucky.performance.render.cache.HeldWorld;

/** FrameSaver: held entities and particles are drawn in every step of the level right before the game's own things. */
@Mixin(FeatureRenderDispatcher.PreparedFrame.class)
public abstract class PreparedFrameMixin {
	@org.spongepowered.asm.mixin.Unique
	private FeatureRenderDispatcher.PreparedFrame unlucky$held() {
		return HeldWorld.with((FeatureRenderDispatcher.PreparedFrame) (Object) this);
	}

	@Inject(method = "executeSolid", at = @At("HEAD"))
	private void unlucky$heldSolid(RenderPass renderPass, CallbackInfo ci) {
		FeatureRenderDispatcher.PreparedFrame held = unlucky$held();
		if (held != null) held.executeSolid(renderPass);
	}

	@Inject(method = "executeTranslucent", at = @At("HEAD"))
	private void unlucky$heldTranslucent(RenderPass renderPass, CallbackInfo ci) {
		FeatureRenderDispatcher.PreparedFrame held = unlucky$held();
		if (held != null) held.executeTranslucent(renderPass);
	}

	@Inject(method = "executeWaterMask", at = @At("HEAD"))
	private void unlucky$heldWaterMask(RenderPass renderPass, CallbackInfo ci) {
		FeatureRenderDispatcher.PreparedFrame held = unlucky$held();
		if (held != null) held.executeWaterMask(renderPass);
	}

	@Inject(method = "executeOutline", at = @At("HEAD"))
	private void unlucky$heldOutline(RenderPass renderPass, CallbackInfo ci) {
		FeatureRenderDispatcher.PreparedFrame held = unlucky$held();
		if (held != null) held.executeOutline(renderPass);
	}

	@Inject(method = "executeTranslucentAfterTerrain", at = @At("HEAD"))
	private void unlucky$heldTranslucentAfterTerrain(RenderPass renderPass, CallbackInfo ci) {
		FeatureRenderDispatcher.PreparedFrame held = unlucky$held();
		if (held != null) held.executeTranslucentAfterTerrain(renderPass);
	}

	@Inject(method = "executeSeeThrough", at = @At("HEAD"))
	private void unlucky$heldSeeThrough(RenderPass renderPass, CallbackInfo ci) {
		FeatureRenderDispatcher.PreparedFrame held = unlucky$held();
		if (held != null) held.executeSeeThrough(renderPass);
	}

	@Inject(method = "executeAlwaysOnTop", at = @At("HEAD"))
	private void unlucky$heldAlwaysOnTop(RenderPass renderPass, CallbackInfo ci) {
		FeatureRenderDispatcher.PreparedFrame held = unlucky$held();
		if (held != null) held.executeAlwaysOnTop(renderPass);
	}

	@Inject(method = "executeOit", at = @At("HEAD"))
	private void unlucky$heldOit(OitStage stage, RenderPass renderPass, CallbackInfo ci) {
		FeatureRenderDispatcher.PreparedFrame held = unlucky$held();
		if (held != null) held.executeOit(stage, renderPass);
	}

	@Inject(method = "hasAnyOutline", at = @At("HEAD"), cancellable = true)
	private void unlucky$heldHasOutline(CallbackInfoReturnable<Boolean> cir) {
		if (unlucky$held() != null && HeldWorld.hasOutline()) cir.setReturnValue(true);
	}

	@Inject(method = "hasAnyWaterMask", at = @At("HEAD"), cancellable = true)
	private void unlucky$heldHasWaterMask(CallbackInfoReturnable<Boolean> cir) {
		FeatureRenderDispatcher.PreparedFrame held = unlucky$held();
		if (held != null && held.hasAnyWaterMask()) cir.setReturnValue(true);
	}

	@Inject(method = "hasAnySeeThrough", at = @At("HEAD"), cancellable = true)
	private void unlucky$heldHasSeeThrough(CallbackInfoReturnable<Boolean> cir) {
		FeatureRenderDispatcher.PreparedFrame held = unlucky$held();
		if (held != null && held.hasAnySeeThrough()) cir.setReturnValue(true);
	}

	@Inject(method = "isEmpty", at = @At("HEAD"), cancellable = true)
	private void unlucky$heldIsNotEmpty(CallbackInfoReturnable<Boolean> cir) {
		FeatureRenderDispatcher.PreparedFrame held = unlucky$held();
		if (held != null && !held.isEmpty()) cir.setReturnValue(false);
	}
}
