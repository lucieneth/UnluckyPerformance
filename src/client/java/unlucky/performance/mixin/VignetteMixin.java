package unlucky.performance.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** In full light the vignette is black, which this blending turns into no change on the whole screen. */
@Mixin(Hud.class)
public abstract class VignetteMixin {
	@WrapWithCondition(method = "extractVignette", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIFFIIIII)V"))
	private boolean unlucky$visible(GuiGraphicsExtractor graphics, GuiPipeline pipeline, Identifier texture, int x, int y, float u,
			float v, int width, int height, int textureWidth, int textureHeight, int color) {
		return (color & 0xFFFFFF) != 0;
	}
}
