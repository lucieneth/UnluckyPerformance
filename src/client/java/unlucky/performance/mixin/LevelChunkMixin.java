package unlucky.performance.mixin;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unlucky.performance.render.cache.NearbyLight;

/** FrameSaver: remembered light is only good until a block changes. */
@Mixin(LevelChunk.class)
public class LevelChunkMixin {
	@Shadow
	@Final
	private Level level;

	@Inject(method = "setBlockState", at = @At("HEAD"))
	private void unlucky$blockChanged(CallbackInfoReturnable<?> cir) {
		if (level.isClientSide()) NearbyLight.changed();
	}

	@Inject(method = "replaceWithPacketData", at = @At("HEAD"))
	private void unlucky$chunkReplaced(CallbackInfo ci) {
		if (level.isClientSide()) NearbyLight.changed();
	}
}
