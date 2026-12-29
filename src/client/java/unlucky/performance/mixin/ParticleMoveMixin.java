package unlucky.performance.mixin;

import java.util.List;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.client.particle.Particle;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import unlucky.performance.feature.FrameSaver;
import unlucky.performance.render.cache.OpenAir;

/** FrameSaver: with no blocks around, a particle moves as far as it wants to. */
@Mixin(Particle.class)
public class ParticleMoveMixin {
	@WrapOperation(method = "move", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Entity;collideBoundingBox(Lnet/minecraft/world/phys/shapes/CollisionContext;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/world/level/Level;Ljava/util/List;)Lnet/minecraft/world/phys/Vec3;"))
	private Vec3 unlucky$openAir(CollisionContext source, Vec3 movement, AABB box, Level level, List<VoxelShape> entities,
			Operation<Vec3> original) {
		if (FrameSaver.skipsParticles() && OpenAir.around(level, box, movement.x, movement.y, movement.z)) return movement;
		return original.call(source, movement, box, level, entities);
	}
}
