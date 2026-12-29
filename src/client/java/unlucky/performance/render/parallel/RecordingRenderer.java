package unlucky.performance.render.parallel;

import java.util.List;

import net.minecraft.client.renderer.feature.FeatureFrameContext;

/** On {@code RenderTypeFeatureRenderer}: lets a private instance write into a recorder. */
public interface RecordingRenderer {
	void unlucky$record(VertexRecorder recorder, FeatureFrameContext context, List<?> submits);
}
