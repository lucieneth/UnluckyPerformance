package unlucky.performance.render.parallel;

import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;

/** On {@link QuadParticleRenderState}. */
public interface ParticleAccess {
	/** Moves the other state's particles behind this one's and leaves it empty. */
	void unlucky$take(QuadParticleRenderState other);

	Storage unlucky$storage(SingleQuadParticle.Layer layer);

	/** On the private {@code QuadParticleRenderState$Storage}: 12 floats and 2 ints per particle. */
	interface Storage {
		float[] unlucky$floats();

		int[] unlucky$ints();

		int unlucky$count();

		void unlucky$append(Storage other);
	}
}
