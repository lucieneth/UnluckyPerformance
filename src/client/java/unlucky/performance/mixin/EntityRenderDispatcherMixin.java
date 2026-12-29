package unlucky.performance.mixin;

import net.minecraft.client.renderer.culling.Frustum;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unlucky.performance.render.terrain.HiddenThings;
import unlucky.performance.render.cache.FrameLookup;

/**
 * ItemFrames culling. This is the earliest point that can drop an entity: say no
 * here and the renderer never extracts a render state for it, so the whole
 * per-frame cost (block model, item model, map texture) goes away rather than
 * being drawn and then discarded.
 */
@Mixin(EntityRenderDispatcher.class)
public class EntityRenderDispatcherMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private void unlucky$cullItemFrames(Entity entity, Frustum frustum, double cameraX, double cameraY,
			double cameraZ, float partialTicks, CallbackInfoReturnable<Boolean> cir) {
		if (!(entity instanceof ItemFrame frame)) return;
		if (FrameLookup.culled(frame, cameraX, cameraY, cameraZ)) {
			cir.setReturnValue(false);
			return;
		}
		int visible = FrameLookup.visible(frame, frustum, cameraX, cameraY, cameraZ);
		if (visible >= 0) {
			cir.setReturnValue(visible == 1 && !(HiddenThings.busy() && HiddenThings.hides(frame, frame.getBoundingBox().inflate(0.5))));
		}
	}

	/** GeometryCache: an item frame that has not changed is not worked out again. */
	@WrapOperation(method = "extractEntity", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;createRenderState(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;"))
	private EntityRenderState unlucky$keepItemFrame(EntityRenderer<?, ?> renderer, Entity entity, float partialTicks,
			Operation<EntityRenderState> original) {
		if (!(entity instanceof ItemFrame frame)) return original.call(renderer, entity, partialTicks);
		EntityRenderState state = FrameLookup.look(frame);
		if (state == null) {
			state = original.call(renderer, entity, partialTicks);
			FrameLookup.keep(frame, state);
		}
		return state;
	}
}
