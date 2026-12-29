package unlucky.performance.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.ParticlesRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.performance.render.cache.HeldWorld;

/** FrameSaver: entities, block entities and particles go into storage of their own, see {@link HeldWorld}. */
@Mixin(LevelRenderer.class)
public abstract class HeldWorldRenderMixin {
	@Shadow
	@Final
	private LevelRenderState levelRenderState;

	@Inject(method = "submitFeatures", at = @At("HEAD"))
	private void unlucky$beginSubmits(LevelRenderState state, SubmitNodeCollector collector, boolean renderOutline, CallbackInfo ci) {
		HeldWorld.beginSubmits();
	}

	@WrapOperation(method = "submitFeatures", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/LevelRenderer;submitEntities(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/state/level/LevelRenderState;Lnet/minecraft/client/renderer/SubmitNodeCollector;)V"))
	private void unlucky$entities(LevelRenderer self, PoseStack poseStack, LevelRenderState state, SubmitNodeCollector collector,
			Operation<Void> original) {
		if (!HeldWorld.reusing()) original.call(self, poseStack, state, HeldWorld.collector(collector));
	}

	@WrapOperation(method = "submitFeatures", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/LevelRenderer;submitBlockEntities(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/state/level/LevelRenderState;Lnet/minecraft/client/renderer/SubmitNodeCollector;)V"))
	private void unlucky$blockEntities(LevelRenderer self, PoseStack poseStack, LevelRenderState state, SubmitNodeCollector collector,
			Operation<Void> original) {
		if (!HeldWorld.reusing()) original.call(self, poseStack, state, HeldWorld.collector(collector));
	}

	@WrapOperation(method = "submitFeatures", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/state/level/ParticlesRenderState;submit(Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V"))
	private void unlucky$particles(ParticlesRenderState particles, SubmitNodeCollector collector, CameraRenderState camera,
			Operation<Void> original) {
		if (!HeldWorld.reusing()) original.call(particles, HeldWorld.collector(collector), camera);
	}

	@WrapOperation(method = "render", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;prepareFrame(Lnet/minecraft/client/renderer/SubmitNodeStorage;)Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;"))
	private FeatureRenderDispatcher.PreparedFrame unlucky$prepare(FeatureRenderDispatcher dispatcher, SubmitNodeStorage storage,
			Operation<FeatureRenderDispatcher.PreparedFrame> original) {
		FeatureRenderDispatcher.PreparedFrame frame = original.call(dispatcher, storage);
		HeldWorld.prepare(dispatcher, frame, levelRenderState.shouldShowEntityOutlines);
		return frame;
	}

	@Inject(method = "render", at = @At("RETURN"))
	private void unlucky$endLevel(CallbackInfo ci) {
		HeldWorld.endLevel();
	}
}
