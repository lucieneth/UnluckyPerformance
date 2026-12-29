package unlucky.performance.render.parallel;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import net.minecraft.client.renderer.StagedVertexBuffer;

/** On {@link StagedVertexBuffer}: adds a mesh built elsewhere after everything written so far. */
public interface StagedBufferAccess {
	void unlucky$append(StagedVertexBuffer.Draw draw, MeshData mesh);

	/** Where everything of this frame is collected before the upload. */
	ByteBufferBuilder unlucky$staging();

	/** On {@link StagedVertexBuffer.Draw}. */
	interface Draw {
		void unlucky$append(MeshData mesh);
	}
}
