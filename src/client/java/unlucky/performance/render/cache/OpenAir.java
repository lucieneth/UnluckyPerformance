package unlucky.performance.render.cache;

import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;

/** FrameSaver: whether the game's search for blocks to collide with is certain to find none. */
public final class OpenAir {
	/** Bigger searches go the normal way. */
	private static final int MOST_BLOCKS = 125;

	private OpenAir() {
	}

	/**
	 * Looks at the same blocks as {@link net.minecraft.world.level.BlockCollisions}: the box and one
	 * block around it, where the outer ones count only if their shape reaches out of their own block.
	 */
	public static boolean around(Level level, AABB box, double xa, double ya, double za) {
		int x0 = Mth.floor(box.minX + Math.min(xa, 0) - 1.0E-7) - 1, x1 = Mth.floor(box.maxX + Math.max(xa, 0) + 1.0E-7) + 1;
		int y0 = Mth.floor(box.minY + Math.min(ya, 0) - 1.0E-7) - 1, y1 = Mth.floor(box.maxY + Math.max(ya, 0) + 1.0E-7) + 1;
		int z0 = Mth.floor(box.minZ + Math.min(za, 0) - 1.0E-7) - 1, z1 = Mth.floor(box.maxZ + Math.max(za, 0) + 1.0E-7) + 1;
		if ((long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1) > MOST_BLOCKS) return false;
		for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
			for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
				if (!(level.getChunk(cx, cz, ChunkStatus.FULL, false) instanceof LevelChunk chunk)) {
					// The game skips a missing chunk; anything else is not ours to judge.
					if (level.getChunk(cx, cz, ChunkStatus.FULL, false) == null) continue;
					return false;
				}
				if (!open(chunk, cx << 4, cz << 4, x0, y0, z0, x1, y1, z1)) return false;
			}
		}
		return true;
	}

	private static boolean open(LevelChunk chunk, int left, int north, int x0, int y0, int z0, int x1, int y1, int z1) {
		LevelChunkSection[] sections = chunk.getSections();
		for (int sy = SectionPos.blockToSectionCoord(y0); sy <= SectionPos.blockToSectionCoord(y1); sy++) {
			int index = chunk.getSectionIndexFromSectionY(sy);
			// Above and below the world there is only air.
			if (index < 0 || index >= sections.length || sections[index].hasOnlyAir()) continue;
			for (int y = Math.max(y0, sy << 4); y <= Math.min(y1, (sy << 4) + 15); y++) {
				int outerY = y == y0 || y == y1 ? 1 : 0;
				for (int z = Math.max(z0, north); z <= Math.min(z1, north + 15); z++) {
					int outerYZ = outerY + (z == z0 || z == z1 ? 1 : 0);
					for (int x = Math.max(x0, left); x <= Math.min(x1, left + 15); x++) {
						int outer = outerYZ + (x == x0 || x == x1 ? 1 : 0);
						if (outer == 3) continue;
						BlockState state = sections[index].getBlockState(x & 15, y & 15, z & 15);
						if (state.isAir()) continue;
						if (outer == 0 || outer == 1 && state.hasLargeCollisionShape()
								|| outer == 2 && state.is(Blocks.MOVING_PISTON)) return false;
					}
				}
			}
		}
		return true;
	}
}
