package unlucky.performance.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.entity.state.ItemFrameRenderState;

/** GeometryCache: frames of a kind share one resolved model. */
@Mixin(ItemFrameRenderState.class)
public interface ItemFrameRenderStateAccessor {
	@Mutable
	@Final
	@Accessor("frameModel")
	void unlucky$setFrameModel(BlockModelRenderState model);
}
