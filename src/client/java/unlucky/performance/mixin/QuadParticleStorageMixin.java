package unlucky.performance.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import unlucky.performance.render.parallel.ParticleAccess;

/** MultiThread: raw access to the particle arrays. */
@Mixin(targets = "net.minecraft.client.renderer.state.level.QuadParticleRenderState$Storage")
public abstract class QuadParticleStorageMixin implements ParticleAccess.Storage {
	@Shadow
	private int capacity;
	@Shadow
	private float[] floatValues;
	@Shadow
	private int[] intValues;
	@Shadow
	private int currentParticleIndex;

	@Shadow
	private void grow() {
		throw new AssertionError();
	}

	@Override
	public float[] unlucky$floats() {
		return floatValues;
	}

	@Override
	public int[] unlucky$ints() {
		return intValues;
	}

	@Override
	public int unlucky$count() {
		return currentParticleIndex;
	}

	@Override
	public void unlucky$append(ParticleAccess.Storage other) {
		int added = other.unlucky$count();
		// Through the class's own method, so arrays other mods keep beside these grow too.
		while (currentParticleIndex + added > capacity) grow();
		System.arraycopy(other.unlucky$floats(), 0, floatValues, currentParticleIndex * 12, added * 12);
		System.arraycopy(other.unlucky$ints(), 0, intValues, currentParticleIndex * 2, added * 2);
		currentParticleIndex += added;
	}
}
