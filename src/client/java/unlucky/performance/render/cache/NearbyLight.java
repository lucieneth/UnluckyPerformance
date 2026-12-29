package unlucky.performance.render.cache;

import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Lightmap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;
import unlucky.performance.feature.FrameSaver;

/**
 * FrameSaver: how bright chests are and which blocks mob shadows fall on, kept until any block or
 * light of the client's world changes. Several frames pass between two such changes even on a busy
 * server, and one counter for everything cannot miss a neighbour the way a finer one could.
 */
public final class NearbyLight {
	/** What a shadow finds at one place: the block below it and how strongly the shadow shows. */
	public record Ground(@Nullable VoxelShape shape, float strength) {
		static final Ground NONE = new Ground(null, 0);
	}

	private static final int MAX_PLACES = 16_384;
	private static final Long2ObjectOpenHashMap<Ground> GROUND = new Long2ObjectOpenHashMap<>();
	private static long revision = 1;
	private static long groundRevision;
	private static int groundDarkness;
	/** Not held on to after leaving. */
	private static WeakReference<Level> groundLevel = new WeakReference<>(null);

	/** For the tests. */
	static long reused;

	private NearbyLight() {
	}

	/** A block or light of the client's world changed, or part of the world came or went. */
	public static void changed() {
		revision++;
	}

	/** Changes with every {@link #changed}; never 0. */
	public static long revision() {
		return revision;
	}

	public static void countReuse() {
		reused++;
	}

	/** Whether answers about this world may be kept. */
	public static boolean usable(@Nullable Level level) {
		return level != null && level == Minecraft.getInstance().level && FrameSaver.keepsLight() && RenderSystem.isOnRenderThread();
	}

	/** What the game would find for a shadow at {@code pos}; null when it has to look itself. */
	public static @Nullable Ground ground(Level level, ChunkAccess chunk, BlockPos pos) {
		int darkness = level.getSkyDarken();
		if (groundRevision != revision || groundDarkness != darkness || groundLevel.get() != level || GROUND.size() >= MAX_PLACES) {
			GROUND.clear();
			groundRevision = revision;
			groundDarkness = darkness;
			groundLevel = new WeakReference<>(level);
		}
		long key = pos.asLong();
		Ground known = GROUND.get(key);
		if (known != null) {
			reused++;
			return known;
		}
		BlockPos below = pos.below();
		BlockState state = chunk.getBlockState(below);
		// Shulker boxes and pistons change shape without a block change.
		if (state.getBlock().hasDynamicShape()) return null;
		Ground found = Ground.NONE;
		if (state.getRenderShape() != RenderShape.INVISIBLE) {
			int brightness = level.getMaxLocalRawBrightness(pos);
			if (brightness > 3 && state.isCollisionShapeFullBlock(chunk, below)) {
				VoxelShape shape = state.getShape(chunk, below);
				if (!shape.isEmpty()) found = new Ground(shape, Lightmap.getBrightness(level.dimensionType(), brightness));
			}
		}
		GROUND.put(key, found);
		return found;
	}
}
