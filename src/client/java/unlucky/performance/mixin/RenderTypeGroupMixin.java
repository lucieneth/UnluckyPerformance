package unlucky.performance.mixin;

import java.util.List;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unlucky.performance.render.cache.HeldWorld;
import unlucky.performance.render.parallel.GroupAccess;
import unlucky.performance.render.parallel.ParallelFrame;

/**
 * MultiThread: finished slices join the group through its own bookkeeping.
 * FrameSaver: a held group can be drawn again from another camera.
 */
@Mixin(targets = "net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer$Group")
public abstract class RenderTypeGroupMixin implements GroupAccess, HeldWorld.HeldGroup {
	/** The type behind each draw, null when the group is only drawn once. */
	@Unique
	private List<RenderType> unlucky$types;

	@Shadow
	@Final
	private List<StagedVertexBuffer.Draw> draws;

	@Shadow
	@Final
	private List<PreparedRenderType> drawRenderTypes;

	@Shadow
	@Final
	private boolean canReorder;

	@Shadow
	private StagedVertexBuffer.Draw getOrAddDraw(RenderType renderType) {
		throw new AssertionError();
	}

	@Inject(method = "<init>", at = @At("RETURN"))
	private void unlucky$remember(CallbackInfo ci) {
		ParallelFrame.group(this);
		unlucky$types = HeldWorld.memory();
	}

	@Inject(method = "getOrAddDraw", at = @At("RETURN"))
	private void unlucky$rememberType(RenderType renderType, CallbackInfoReturnable<StagedVertexBuffer.Draw> cir) {
		if (unlucky$types != null && unlucky$types.size() < draws.size()) unlucky$types.add(renderType);
	}

	@Override
	public void unlucky$refresh(StagedVertexBuffer buffer) {
		for (int i = 0; i < draws.size(); i++) {
			drawRenderTypes.set(i, unlucky$types.get(i).prepare());
			buffer.requestIndexCount(draws.get(i));
		}
	}

	@Override
	public boolean unlucky$canReorder() {
		return canReorder;
	}

	@Override
	public StagedVertexBuffer.Draw unlucky$draw(RenderType type) {
		return getOrAddDraw(type);
	}
}
