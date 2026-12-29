package unlucky.performance.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.entity.ItemFrameRenderer;
import net.minecraft.client.renderer.entity.state.ItemFrameRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.decoration.ItemFrame;

import unlucky.performance.render.cache.FrameLookup;
import unlucky.performance.render.cache.RenderCache;

/** GeometryCache: the frame's own model is resolved once, not for every frame on every frame. */
@Mixin(ItemFrameRenderer.class)
public abstract class ItemFrameRendererMixin {
	private static final String EXTRACT = "extractRenderState(Lnet/minecraft/world/entity/decoration/ItemFrame;Lnet/minecraft/client/renderer/entity/state/ItemFrameRenderState;F)V";

	/** A state used again must not write into the shared model. */
	@Inject(method = EXTRACT, at = @At("HEAD"))
	private void unlucky$ownModel(ItemFrame entity, ItemFrameRenderState state, float partialTicks, CallbackInfo ci) {
		if (RenderCache.isShared(state.frameModel)) {
			((ItemFrameRenderStateAccessor) state).unlucky$setFrameModel(new BlockModelRenderState());
		}
	}

	/** ItemFrames: frames appear gradually near its cap. */
	@ModifyVariable(method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemFrameRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
			at = @At("HEAD"), argsOnly = true)
	private SubmitNodeCollector unlucky$fade(SubmitNodeCollector collector, @Local(argsOnly = true) ItemFrameRenderState state,
			@Local(argsOnly = true) CameraRenderState camera) {
		return FrameLookup.fading(state, camera.pos, collector);
	}

	@WrapOperation(method = EXTRACT, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/block/BlockModelResolver;updateForItemFrame(Lnet/minecraft/client/renderer/block/BlockModelRenderState;ZZ)V"))
	private void unlucky$shareModel(BlockModelResolver resolver, BlockModelRenderState model, boolean glowing, boolean map,
			Operation<Void> original, @Local(argsOnly = true) ItemFrameRenderState state) {
		BlockModelRenderState shared = RenderCache.itemFrame(resolver, glowing, map);
		if (shared == null) original.call(resolver, model, glowing, map);
		else ((ItemFrameRenderStateAccessor) state).unlucky$setFrameModel(shared);
	}
}
