package unlucky.performance.mixin;

import java.util.List;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unlucky.performance.render.parallel.ParallelFrame;
import unlucky.performance.render.parallel.RecordingRenderer;
import unlucky.performance.render.parallel.VertexRecorder;

/** MultiThread: item, block model and mob vertices are built in slices. */
// Ahead of ETF (800): its hook in getVertexBuilder keeps static state a worker must not touch.
@Mixin(value = RenderTypeFeatureRenderer.class, priority = 500)
public abstract class RenderTypeFeatureRendererMixin implements RecordingRenderer, unlucky.performance.render.cache.HeldWorld.Refreshable {
	@Shadow
	@Final
	private List<?> groups;

	/** Set only on the private copies the workers use. */
	@Unique
	private VertexRecorder unlucky$recorder;

	@Shadow
	protected abstract void buildGroup(FeatureFrameContext context, List<?> submits);

	@WrapOperation(method = "prepareGroup", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/feature/RenderTypeFeatureRenderer;buildGroup(Lnet/minecraft/client/renderer/feature/FeatureFrameContext;Ljava/util/List;)V"))
	private void unlucky$buildInSlices(RenderTypeFeatureRenderer<?> self, FeatureFrameContext context, List<?> submits,
			Operation<Void> original) {
		if (ParallelFrame.buildGroup(self, context, submits)) return;
		int helpers = ParallelFrame.beginMobs(self, context, submits);
		try {
			original.call(self, context, submits);
		} finally {
			if (helpers > 0) ParallelFrame.finishMobs(helpers);
		}
	}

	@Inject(method = "getVertexBuilder", at = @At("HEAD"), cancellable = true)
	private void unlucky$recordVertices(RenderType type, CallbackInfoReturnable<VertexConsumer> cir) {
		if (unlucky$recorder != null) cir.setReturnValue(unlucky$recorder.getVertexBuilder(type));
	}

	@Override
	public void unlucky$record(VertexRecorder recorder, FeatureFrameContext context, List<?> submits) {
		unlucky$recorder = recorder;
		buildGroup(context, submits);
	}

	/** FrameSaver: the held draws get this frame's camera. */
	@Override
	public void unlucky$refresh(net.minecraft.client.renderer.StagedVertexBuffer buffer) {
		for (Object group : groups) ((unlucky.performance.render.cache.HeldWorld.HeldGroup) group).unlucky$refresh(buffer);
	}
}
