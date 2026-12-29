package unlucky.performance.mixin;

import java.util.Set;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import unlucky.performance.render.parallel.CubeShape;
import unlucky.performance.render.parallel.ModelCubes;

/** MultiThread: a cube's vertices can be written later, by another thread. */
@Mixin(ModelPart.Cube.class)
public abstract class ModelCubeMixin implements CubeShape.Holder {
	@Unique
	private static final boolean UNLUCKY$SODIUM = FabricLoader.getInstance().isModLoaded("sodium");
	@Shadow
	@Final
	public ModelPart.Polygon[] polygons;
	@Shadow
	@Final
	public float minX, minY, minZ, maxX, maxY, maxZ;
	@Unique
	private float unlucky$growX, unlucky$growY, unlucky$growZ;
	@Unique
	private boolean unlucky$mirror;
	@Unique
	private int unlucky$faces;
	@Unique
	private CubeShape unlucky$shape;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void unlucky$remember(int u, int v, float minX, float minY, float minZ, float width, float height, float depth,
			float growX, float growY, float growZ, boolean mirror, float textureWidth, float textureHeight,
			Set<Direction> faces, CallbackInfo ci) {
		unlucky$growX = growX;
		unlucky$growY = growY;
		unlucky$growZ = growZ;
		unlucky$mirror = mirror;
		for (Direction face : faces) unlucky$faces |= 1 << face.ordinal();
	}

	@Override
	public CubeShape unlucky$shape() {
		if (unlucky$shape == null || !unlucky$shape.describes(polygons)) {
			unlucky$shape = new CubeShape(polygons, unlucky$faces, unlucky$mirror, UNLUCKY$SODIUM,
					minX - unlucky$growX, minY - unlucky$growY, minZ - unlucky$growZ,
					maxX + unlucky$growX, maxY + unlucky$growY, maxZ + unlucky$growZ);
		}
		return unlucky$shape;
	}

	@Inject(method = "compile", at = @At("HEAD"), cancellable = true)
	private void unlucky$putOff(PoseStack.Pose pose, VertexConsumer builder, int light, int overlay, int color, CallbackInfo ci) {
		if (ModelCubes.add((ModelPart.Cube) (Object) this, pose, builder, light, overlay, color)) ci.cancel();
	}
}
