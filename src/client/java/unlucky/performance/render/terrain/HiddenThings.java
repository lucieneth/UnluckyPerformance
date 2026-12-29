package unlucky.performance.render.terrain;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;

/** Which mobs and block entities {@link HiddenTerrain} may leave out, and how much room they need. */
public final class HiddenThings {
	/** Answers for one box in the world. Set while terrain is being looked at, which takes Sodium. */
	interface Check {
		boolean hides(double minX, double minY, double minZ, double maxX, double maxY, double maxZ);
	}

	static Check terrain;

	private HiddenThings() {
	}

	/** Whether anything can be hidden at the moment. */
	public static boolean busy() {
		return terrain != null;
	}

	/** @param box what the game tests against the view, already with its half block of room */
	public static boolean hides(Entity entity, AABB box) {
		// A shadow falls up to a block below its owner, and flames stand above it.
		double below = entity.onGround() ? 0 : 1, above = entity.isOnFire() ? entity.getBbHeight() / 2 : 0;
		return terrain.hides(box.minX, box.minY - below, box.minZ, box.maxX, box.maxY + above, box.maxZ)
				&& !showsThroughWalls(entity);
	}

	/** Names, outlines, and leashes that reach out of the hiding place. */
	private static boolean showsThroughWalls(Entity entity) {
		return entity instanceof Avatar || entity instanceof Display.TextDisplay || entity.shouldShowName()
				|| entity.hasCustomName() && entity == Minecraft.getInstance().crosshairPickEntity
				|| entity instanceof Leashable leashable && leashable.getLeashHolder() != null
				|| Minecraft.getInstance().shouldEntityAppearGlowing(entity);
	}

	public static boolean hides(BlockEntity block) {
		if (terrain == null) return false;
		BlockPos at = block.getBlockPos();
		double minX = at.getX(), minY = at.getY(), minZ = at.getZ(), maxX = minX + 1, maxY = minY + 1, maxZ = minZ + 1;
		if (block instanceof ChestBlockEntity || block instanceof EnderChestBlockEntity) {
			// Room for the open lid, and for the other half, which one of the two draws.
			maxY += 0.6;
			BlockState state = block.getBlockState();
			if (state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
				Direction other = ChestBlock.getConnectedDirection(state);
				minX += Math.min(0, other.getStepX());
				maxX += Math.max(0, other.getStepX());
				minZ += Math.min(0, other.getStepZ());
				maxZ += Math.max(0, other.getStepZ());
			}
		} else if (!(block instanceof SignBlockEntity)) {
			double room = block instanceof ShulkerBoxBlockEntity ? 0.6 : 1;
			minX -= room;
			minY -= room;
			minZ -= room;
			maxX += room;
			maxY += room;
			maxZ += room;
		}
		return terrain.hides(minX, minY, minZ, maxX, maxY, maxZ);
	}
}
