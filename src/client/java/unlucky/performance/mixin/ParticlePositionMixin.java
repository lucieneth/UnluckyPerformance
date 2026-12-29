package unlucky.performance.mixin;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import unlucky.performance.render.parallel.ParticlePosition;

/** MultiThread: the view check the particle loop makes. */
@Mixin(Particle.class)
public abstract class ParticlePositionMixin implements ParticlePosition {
	@Shadow
	protected double x;
	@Shadow
	protected double y;
	@Shadow
	protected double z;

	@Override
	public boolean unlucky$inFrustum(Frustum frustum) {
		return frustum.pointInFrustum(x, y, z);
	}
}
