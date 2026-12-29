package unlucky.performance.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.QuadParticleGroup;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.ParticleGroupRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unlucky.performance.render.parallel.ParallelFrame;

/** MultiThread: particle positions and light are worked out in slices. */
@Mixin(QuadParticleGroup.class)
public abstract class QuadParticleGroupMixin extends ParticleGroup<SingleQuadParticle> {
	@Shadow
	@Final
	private QuadParticleRenderState particleTypeRenderState;

	private QuadParticleGroupMixin(ParticleEngine engine) {
		super(engine);
	}

	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void unlucky$extractInSlices(Frustum frustum, Camera camera, float partialTick,
			CallbackInfoReturnable<ParticleGroupRenderState> cir) {
		if (ParallelFrame.extractParticles(particles, particleTypeRenderState, frustum, camera, partialTick)) {
			cir.setReturnValue(particleTypeRenderState);
		}
	}
}
