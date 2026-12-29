package unlucky.performance.render.parallel;

import net.minecraft.client.renderer.culling.Frustum;

/** On {@code Particle}, whose position is protected. */
public interface ParticlePosition {
	boolean unlucky$inFrustum(Frustum frustum);
}
