package unlucky.performance.mixin;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import unlucky.performance.render.parallel.CubeTarget;

/** MultiThread: where the buffer is now. */
@Mixin(ByteBufferBuilder.class)
public interface ByteBufferBuilderAccessor extends CubeTarget.Bytes {
	@Override
	@Accessor("pointer")
	long unlucky$start();
}
