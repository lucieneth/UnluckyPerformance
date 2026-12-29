package unlucky.performance.mixin;

import unlucky.performance.Features;
import com.mojang.blaze3d.platform.FramerateLimitTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FramerateLimitTracker.class)
public class FramerateLimitTrackerMixin {
	/** FocusFps: the unfocused cap, on top of whatever vanilla already decided. */
	@Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
	private void unlucky$focusFps(CallbackInfoReturnable<Integer> cir) {
		cir.setReturnValue(Features.FOCUS_FPS.apply(cir.getReturnValue()));
	}
}
