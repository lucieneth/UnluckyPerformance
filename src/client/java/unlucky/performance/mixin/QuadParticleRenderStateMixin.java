package unlucky.performance.mixin;

import java.util.Map;

import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import unlucky.performance.render.parallel.ParticleAccess;

/** MultiThread: joins the slices' particles in their original order. */
@Mixin(QuadParticleRenderState.class)
public abstract class QuadParticleRenderStateMixin implements ParticleAccess {
	@Shadow
	@Final
	private Map<SingleQuadParticle.Layer, Object> particles;
	@Shadow
	private int particleCount;

	@Override
	public void unlucky$take(QuadParticleRenderState other) {
		QuadParticleRenderStateMixin source = (QuadParticleRenderStateMixin) (Object) other;
		for (var iterator = source.particles.entrySet().iterator(); iterator.hasNext(); ) {
			var entry = iterator.next();
			Object own = particles.get(entry.getKey());
			if (own != null) {
				((Storage) own).unlucky$append((Storage) entry.getValue());
			} else {
				particles.put(entry.getKey(), entry.getValue());
				iterator.remove();
			}
		}
		particleCount += source.particleCount;
		other.clear();
	}

	@Override
	public Storage unlucky$storage(SingleQuadParticle.Layer layer) {
		return (Storage) particles.get(layer);
	}
}
