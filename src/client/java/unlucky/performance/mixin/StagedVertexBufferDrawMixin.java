package unlucky.performance.mixin;

import com.mojang.blaze3d.vertex.MeshData;
import net.minecraft.client.renderer.StagedVertexBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import unlucky.performance.render.parallel.StagedBufferAccess;

/** MultiThread: takes meshes the workers built. */
@Mixin(StagedVertexBuffer.Draw.class)
public abstract class StagedVertexBufferDrawMixin implements StagedBufferAccess.Draw {
	@Shadow
	private void append(MeshData mesh) {
		throw new AssertionError();
	}

	@Override
	public void unlucky$append(MeshData mesh) {
		append(mesh);
	}
}
