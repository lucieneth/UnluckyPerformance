package unlucky.performance.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.feature.FeatureRendererMap;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.sprite.AtlasManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;
import unlucky.performance.render.cache.DispatcherAccess;

/** FrameSaver: a second dispatcher holds entities and particles for several frames. */
@Mixin(FeatureRenderDispatcher.class)
public interface FeatureRenderDispatcherMixin extends DispatcherAccess {
	@Override
	@Accessor("modelManager")
	ModelManager unlucky$modelManager();

	@Override
	@Accessor("atlasManager")
	AtlasManager unlucky$atlasManager();

	@Override
	@Accessor("font")
	Font unlucky$font();

	@Override
	@Accessor("gameRenderState")
	GameRenderState unlucky$gameRenderState();

	@Override
	@Accessor("featureRenderers")
	FeatureRendererMap unlucky$renderers();

	@Override
	@Mutable
	@Accessor("stagedVertexBuffer")
	void unlucky$setBuffer(StagedVertexBuffer buffer);
}
