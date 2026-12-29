package unlucky.performance.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import unlucky.performance.feature.FrameSaver;
import unlucky.performance.render.terrain.HiddenThings;

/**
 * FastTerrain: an entity behind terrain is not drawn. FrameSaver: the game's own test for an entity outside the view, made before Sodium looks up its
 * glow and its place in the terrain. The late priority puts this around Sodium's wrapper.
 */
@Mixin(value = EntityRenderer.class, priority = 1500)
public abstract class EntityViewMixin<T extends Entity> {
	@Shadow
	protected abstract AABB getBoundingBoxForCulling(T entity, float partialTicks);

	@Shadow
	protected abstract boolean affectedByCulling(T entity);

	@WrapMethod(method = "shouldRender")
	private boolean unlucky$outOfView(T entity, Frustum culler, double camX, double camY, double camZ, float partialTicks,
			Operation<Boolean> original) {
		if (FrameSaver.skipsEntities() && affectedByCulling(entity)) {
			AABB box = getBoundingBoxForCulling(entity, partialTicks).inflate(0.5);
			if (!box.hasNaN() && box.getSize() != 0.0 && !culler.isVisible(box)
					&& !(entity instanceof Leashable leashed && leashed.getLeashHolder() != null)) return false;
		}
		if (!original.call(entity, culler, camX, camY, camZ, partialTicks)) return false;
		if (!HiddenThings.busy() || !affectedByCulling(entity)) return true;
		AABB box = getBoundingBoxForCulling(entity, partialTicks);
		return box.hasNaN() || box.getSize() == 0.0 || !HiddenThings.hides(entity, box.inflate(0.5));
	}
}
