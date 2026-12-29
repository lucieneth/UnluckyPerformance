package unlucky.performance.mixin;

import com.mojang.blaze3d.vertex.PoseStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import unlucky.performance.render.parallel.ModelCubes;

/** MultiThread: whether normals keep their length. */
@Mixin(PoseStack.Pose.class)
public interface PoseMixin extends ModelCubes.TrustedNormals {
	@Override
	@Accessor("trustedNormals")
	boolean unlucky$trustedNormals();
}
