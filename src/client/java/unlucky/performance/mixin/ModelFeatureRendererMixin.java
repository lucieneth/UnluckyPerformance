package unlucky.performance.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;

import unlucky.performance.render.cache.RenderCache;
import unlucky.performance.render.cache.VertexAccess;
import unlucky.performance.render.parallel.ModelCubes;

/** GeometryCache: models that stand still are drawn from kept vertices. */
@Mixin(ModelFeatureRenderer.class)
public abstract class ModelFeatureRendererMixin extends RenderTypeFeatureRenderer<ModelFeatureRenderer.Submit<?>> {
	// Around the whole call, so the texture mods' hooks at its start and end are skipped as a pair.
	@WrapOperation(method = "buildGroup", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/feature/ModelFeatureRenderer;prepareModel(Lnet/minecraft/client/renderer/feature/ModelFeatureRenderer$Submit;)V"))
	private void unlucky$drawKept(ModelFeatureRenderer self, ModelFeatureRenderer.Submit<?> submit, Operation<Void> original) {
		RenderCache.Entry entry = RenderCache.find(submit);
		if (entry != null && getVertexBuilder(submit.renderType()) instanceof VertexAccess target) {
			// The cache reads the vertices right after they were written.
			boolean later = ModelCubes.pause();
			try {
				RenderCache.draw(entry, submit.pose(), target, () -> original.call(self, submit));
			} finally {
				ModelCubes.resume(later);
			}
		} else {
			original.call(self, submit);
		}
	}
}
