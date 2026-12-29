package unlucky.performance.mixin;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import net.minecraft.client.renderer.StagedVertexBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import unlucky.performance.render.parallel.StagedBufferAccess;

/** MultiThread: takes meshes the workers built. */
@Mixin(StagedVertexBuffer.class)
public abstract class StagedVertexBufferMixin implements StagedBufferAccess {
	@Shadow
	@Final
	private ByteBufferBuilder stagingBuffer;

	@Shadow
	private void finishLastVertexBuilder() {
		throw new AssertionError();
	}

	@Override
	public void unlucky$append(StagedVertexBuffer.Draw draw, MeshData mesh) {
		// Whatever the game was writing comes first.
		finishLastVertexBuilder();
		((StagedBufferAccess.Draw) draw).unlucky$append(mesh);
	}

	@Override
	public ByteBufferBuilder unlucky$staging() {
		return stagingBuffer;
	}
}
