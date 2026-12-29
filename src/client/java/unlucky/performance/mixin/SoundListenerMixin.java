package unlucky.performance.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The sound thread hears about the camera only when it moved, not every frame. */
@Mixin(SoundEngine.class)
public abstract class SoundListenerMixin {
	/** Null when the engine may not know the last position any more. */
	@Unique private Vec3 unlucky$position;
	@Unique private final Vector3f unlucky$forward = new Vector3f(), unlucky$up = new Vector3f();

	@Inject(method = "updateSource", at = @At("HEAD"), cancellable = true)
	private void unlucky$samePlace(Camera camera, CallbackInfo ci) {
		if (!camera.isInitialized()) return;
		Vec3 position = camera.position();
		if (position.equals(unlucky$position) && unlucky$forward.equals(camera.forwardVector()) && unlucky$up.equals(camera.upVector())) {
			ci.cancel();
			return;
		}
		unlucky$position = position;
		unlucky$forward.set(camera.forwardVector());
		unlucky$up.set(camera.upVector());
	}

	/** Starting again resets the listener, and stopping drops what is still on its way to it. */
	@Inject(method = {"loadLibrary", "stopAll"}, at = @At("RETURN"))
	private void unlucky$forget(CallbackInfo ci) {
		unlucky$position = null;
	}
}
