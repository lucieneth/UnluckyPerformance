package unlucky.performance.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import unlucky.performance.render.terrain.HiddenThings;

/** FastTerrain: chests and the like behind terrain are not worked out. Beacons and other far-reaching ones always are. */
@Mixin(BlockEntityRenderDispatcher.class)
public class BlockEntityViewMixin {
	@WrapOperation(method = "tryExtractRenderState", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderer;shouldRender(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/phys/Vec3;)Z"))
	private boolean unlucky$hidden(BlockEntityRenderer<?, ?> renderer, BlockEntity block, Vec3 camera, Operation<Boolean> original) {
		return original.call(renderer, block, camera) && (renderer.shouldRenderOffScreen() || !HiddenThings.hides(block));
	}
}
