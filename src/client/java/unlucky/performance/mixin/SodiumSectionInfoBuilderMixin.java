package unlucky.performance.mixin;

import net.caffeinemc.mods.sodium.client.render.chunk.data.BuiltSectionInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unlucky.performance.render.terrain.SectionCells;

import java.util.function.Supplier;

/** FastTerrain: a finished section knows where its blocks are. */
@Mixin(value = BuiltSectionInfo.Builder.class, remap = false)
abstract class SodiumSectionInfoBuilderMixin implements SectionCells.Source {
	@Unique
	private Supplier<long[]> unlucky$notes;

	@Override
	public void unlucky$notes(Supplier<long[]> cells) {
		unlucky$notes = cells;
	}

	@Inject(method = "build", at = @At("RETURN"))
	private void unlucky$keepNotes(CallbackInfoReturnable<BuiltSectionInfo> cir) {
		if (unlucky$notes != null) ((SectionCells.Holder) cir.getReturnValue()).unlucky$cells(unlucky$notes.get());
	}
}
