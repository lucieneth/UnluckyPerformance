package unlucky.performance.mixin;

import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import net.caffeinemc.mods.sodium.client.model.quad.properties.ModelQuadFacing;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkBuildBuffers;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.buffers.BakedChunkModelBuilder;
import net.caffeinemc.mods.sodium.client.render.chunk.data.BuiltSectionInfo;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.performance.render.terrain.SectionCells;

/** FastTerrain: the notes of all buffers go to the section that is built with them. */
@Mixin(value = ChunkBuildBuffers.class, remap = false)
abstract class SodiumBuildBuffersMixin {
	@Shadow
	@Final
	private Reference2ReferenceOpenHashMap<TerrainRenderPass, BakedChunkModelBuilder> builders;

	@Inject(method = "init", at = @At("TAIL"))
	private void unlucky$takeNotes(BuiltSectionInfo.Builder section, int sectionIndex, CallbackInfo ci) {
		builders.forEach((pass, builder) -> {
			for (ModelQuadFacing facing : ModelQuadFacing.VALUES) {
				((SectionCells.Notes) builder.getVertexBuffer(facing)).unlucky$facing(facing.ordinal());
			}
		});
		((SectionCells.Source) section).unlucky$notes(() -> {
			long[] cells = new long[SectionCells.SIZE];
			float[] sticksOut = {0};
			builders.forEach((pass, builder) -> {
				for (ModelQuadFacing facing : ModelQuadFacing.VALUES) {
					SectionCells.Notes notes = (SectionCells.Notes) builder.getVertexBuffer(facing);
					// Their quads get sorted, whatever way they face.
					cells[pass.isTranslucent() ? SectionCells.SEE_THROUGH : facing.ordinal()] |= notes.unlucky$filled();
					sticksOut[0] = Math.max(sticksOut[0], notes.unlucky$sticksOut());
				}
			});
			cells[SectionCells.STICKS_OUT] = Float.floatToRawIntBits(sticksOut[0]);
			return cells;
		});
	}
}
