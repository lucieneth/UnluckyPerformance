package unlucky.performance.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.caffeinemc.mods.sodium.client.render.chunk.shader.ShaderCompilationParameters;
import net.caffeinemc.mods.sodium.client.render.chunk.shader.SodiumTerrainPipelines;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unlucky.performance.feature.FastTerrain;
import unlucky.performance.render.terrain.FastTerrainPixels;

/** FastTerrain: ordinary terrain is drawn with our own pixel shader. */
@Mixin(value = SodiumTerrainPipelines.class, remap = false)
abstract class SodiumTerrainPipelinesMixin {
	@Shadow
	private static RenderPipeline createShader(ShaderCompilationParameters parameters) {
		throw new AssertionError();
	}

	@Inject(method = "compileProgram", at = @At("HEAD"), cancellable = true)
	private static void unlucky$fast(ShaderCompilationParameters parameters, CallbackInfoReturnable<RenderPipeline> cir) {
		if (parameters.stage() == null && FastTerrain.pixels()) cir.setReturnValue(FastTerrainPixels.pipeline(parameters, () -> createShader(parameters)));
	}

	@ModifyArg(method = "createShader", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/pipeline/RenderPipeline$Builder;withFragmentShader(Lnet/minecraft/resources/Identifier;)Lcom/mojang/blaze3d/pipeline/RenderPipeline$Builder;"))
	private static Identifier unlucky$shader(Identifier shader) {
		return FastTerrainPixels.building() ? FastTerrainPixels.SHADER : shader;
	}

	@ModifyArg(method = "createShader", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/pipeline/RenderPipeline$Builder;withLocation(Lnet/minecraft/resources/Identifier;)Lcom/mojang/blaze3d/pipeline/RenderPipeline$Builder;"))
	private static Identifier unlucky$location(Identifier location) {
		return FastTerrainPixels.building() ? Identifier.fromNamespaceAndPath("unlucky-performance", FastTerrainPixels.SHADER.getPath() + "_" + location.getPath()) : location;
	}
}
