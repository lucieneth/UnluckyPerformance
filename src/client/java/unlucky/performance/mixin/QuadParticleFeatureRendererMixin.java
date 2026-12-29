package unlucky.performance.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.feature.QuadParticleFeatureRenderer;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import unlucky.performance.render.parallel.ParallelFrame;

/** MultiThread: particle vertices are built in slices. */
@Mixin(QuadParticleFeatureRenderer.class)
public abstract class QuadParticleFeatureRendererMixin {
	@WrapOperation(method = "prepareGroup", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/state/level/QuadParticleRenderState;buildLayer(Lnet/minecraft/client/particle/SingleQuadParticle$Layer;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V"))
	private void unlucky$buildInSlices(QuadParticleRenderState particles, SingleQuadParticle.Layer layer, VertexConsumer buffer,
			Operation<Void> original, @Local StagedVertexBuffer staged, @Local StagedVertexBuffer.Draw draw) {
		if (!ParallelFrame.buildParticles(particles, layer, staged, draw)) original.call(particles, layer, buffer);
	}
}
