package unlucky.performance.render.parallel;

import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.rendertype.RenderType;

/** On {@code RenderTypeFeatureRenderer$Group}, which is private. */
public interface GroupAccess {
	boolean unlucky$canReorder();

	StagedVertexBuffer.Draw unlucky$draw(RenderType type);
}
