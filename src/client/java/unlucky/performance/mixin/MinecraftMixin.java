package unlucky.performance.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.renderpearl.api.device.GpuSurface;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import unlucky.performance.feature.WholeFrames;

@Mixin(Minecraft.class)
public class MinecraftMixin {
	@Shadow
	@Final
	private GpuSurface windowSurface;

	/** WholeFrames: the way finished frames are handed to the window. */
	@ModifyExpressionValue(method = "renderFrame", at = @At(value = "INVOKE",
			target = "Lcom/mojang/renderpearl/api/device/GpuSurface$PresentMode;getSupportedVsyncMode(Ljava/util/Collection;Z)Lcom/mojang/renderpearl/api/device/GpuSurface$PresentMode;"))
	private GpuSurface.PresentMode unlucky$wholeFrames(GpuSurface.PresentMode mode) {
		return WholeFrames.choose(mode, windowSurface);
	}
}
