package unlucky.performance.mixin;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.performance.render.cache.NearbyLight;

/** FrameSaver: mobs that stand together share what is known about the ground under them. */
@Mixin(EntityRenderer.class)
public abstract class EntityShadowMixin {
	@Inject(method = "extractShadowPiece", at = @At("HEAD"), cancellable = true)
	private void unlucky$knownGround(EntityRenderState state, Level level, float pow, BlockPos.MutableBlockPos pos, ChunkAccess chunk,
			CallbackInfo ci) {
		if (!NearbyLight.usable(level)) return;
		NearbyLight.Ground ground = NearbyLight.ground(level, chunk, pos);
		if (ground == null) return;
		ci.cancel();
		if (ground.shape() == null) return;
		float powerAtDepth = pow - (float) (state.y - pos.getY()) * 0.5F;
		state.shadowPieces.add(new EntityRenderState.ShadowPiece((float) (pos.getX() - state.x), (float) (pos.getY() - state.y),
				(float) (pos.getZ() - state.z), ground.shape(), Math.clamp(powerAtDepth * 0.5F * ground.strength(), 0.0F, 1.0F)));
	}
}
