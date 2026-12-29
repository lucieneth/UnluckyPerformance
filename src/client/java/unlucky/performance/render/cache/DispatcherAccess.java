package unlucky.performance.render.cache;

import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.feature.FeatureRendererMap;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.sprite.AtlasManager;

/** The parts of the game's dispatcher that a second one needs. */
public interface DispatcherAccess {
	ModelManager unlucky$modelManager();

	AtlasManager unlucky$atlasManager();

	Font unlucky$font();

	GameRenderState unlucky$gameRenderState();

	FeatureRendererMap unlucky$renderers();

	void unlucky$setBuffer(StagedVertexBuffer buffer);
}
