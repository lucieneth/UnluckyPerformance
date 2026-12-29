package unlucky.performance.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.ParticlesRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.performance.render.cache.HeldWorld;

/** FrameSaver: nothing is looked up for a frame that draws the held entities and particles again. */
@Mixin(LevelExtractor.class)
public abstract class HeldWorldExtractMixin {
	@Inject(method = "extract", at = @At("HEAD"))
	private void unlucky$decide(DeltaTracker deltaTracker, Camera camera, float partialTicks, CallbackInfo ci) {
		HeldWorld.decide(camera);
	}

	@Inject(method = "allChanged", at = @At("HEAD"))
	private void unlucky$expire(CallbackInfo ci) {
		HeldWorld.expire();
	}

	@WrapWithCondition(method = "extract", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;extractVisibleEntities(Lnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;Lnet/minecraft/client/DeltaTracker;Lnet/minecraft/client/renderer/state/level/LevelRenderState;)V"))
	private boolean unlucky$entities(LevelExtractor self, Camera camera, Frustum frustum, DeltaTracker delta, LevelRenderState state) {
		return !HeldWorld.reusing();
	}

	@WrapWithCondition(method = "extract", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;extractVisibleBlockEntities(Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/state/level/LevelRenderState;)V"))
	private boolean unlucky$blockEntities(LevelExtractor self, Camera camera, float partialTick, LevelRenderState state) {
		return !HeldWorld.reusing();
	}

	@WrapWithCondition(method = "extract", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/particle/ParticleEngine;extract(Lnet/minecraft/client/renderer/state/level/ParticlesRenderState;Lnet/minecraft/client/renderer/culling/Frustum;Lnet/minecraft/client/Camera;F)V"))
	private boolean unlucky$particles(ParticleEngine engine, ParticlesRenderState state, Frustum frustum, Camera camera, float partialTick) {
		return !HeldWorld.reusing();
	}
}
