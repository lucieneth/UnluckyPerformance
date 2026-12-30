package unlucky.performance.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.performance.benchmark.Benchmark;
import unlucky.performance.util.SpeedTrial;

/** Times frames for {@link SpeedTrial}, which leaves out the wait for the frame limit, and for {@link Benchmark}. */
@Mixin(Minecraft.class)
public abstract class SpeedTrialMixin {
	@Inject(method = "renderFrame", at = @At("HEAD"))
	private void unlucky$beginTrial(CallbackInfo ci) {
		Benchmark.beginFrame();
		SpeedTrial.beginFrame();
	}

	@Inject(method = "renderFrame", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;endFrame()V"))
	private void unlucky$endTrial(CallbackInfo ci) {
		SpeedTrial.endFrame();
	}
}
