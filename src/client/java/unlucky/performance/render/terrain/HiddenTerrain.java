package unlucky.performance.render.terrain;

import unlucky.performance.UnluckyPerformance;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.chunk.LocalSectionIndex;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderList;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegion;
import net.minecraft.client.Minecraft;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.slf4j.Logger;
import unlucky.performance.feature.FastTerrain;
import unlucky.performance.render.parallel.ParallelFrame;

/**
 * Leaves out the terrain that other terrain hides.
 *
 * <p>Sodium already skips what can't be reached through open blocks, but behind a hill or a wood
 * nearly everything can. So the depth of a finished picture is read back every few milliseconds, and
 * {@link Cover} finds what is fully behind it: whole sections, or all their faces of one direction. That answer is a few frames old when it
 * arrives, so it only counts while the eye is on the way it was expected to take, and never for terrain that lost its
 * cover since. Everything unknown is drawn. Render thread only, except for {@link #judge}.
 */
public final class HiddenTerrain {
	private static final Logger LOGGER = UnluckyPerformance.LOGGER;
	/** Between two looks, while something moves and while nothing does. */
	private static final long BUSY = 8_000_000L, STILL = 100_000_000L;
	private static final int SECTIONS = RenderRegion.REGION_SIZE;
	/** From the middle of a section to its corners. */
	private static final double RADIUS = Math.sqrt(3) * 8.5;
	/** So many changes at once, and it is cheaper to look again. */
	private static final int MANY = 256;

	/** For the tests: sections in view, and how many of them were left out. */
	public static int inView, skipped;
	/** For the tests: draws everything for comparison, without starting over. */
	public static boolean showAll;
	/** For the tests: mobs and chests that were left out so far. */
	public static long things;

	private record View(Matrix4f toScreen, double cameraX, double cameraY, double cameraZ,
			double eyeX, double eyeY, double eyeZ, boolean zeroToOne, long change, long time) {
		boolean same(View other) {
			return cameraX == other.cameraX && cameraY == other.cameraY && cameraZ == other.cameraZ && toScreen.equals(other.toScreen);
		}

		boolean on(Cover.Way way, View from) {
			return way.holds(eyeX - from.eyeX, eyeY - from.eyeY, eyeZ - from.eyeZ);
		}
	}

	/** @param hidden for each list the directions to leave out of its 256 sections, for this very view and again for everywhere on the way */
	private record Answer(View view, Cover cover, Cover.Way way, ChunkRenderList[] lists, int[][] origins, byte[][] hidden) {
	}

	/** @param covered nothing behind it needed it, so only the section itself has to be looked at again */
	private record Change(long number, int x, int y, int z, boolean covered) {
	}

	private static final ExecutorService THREAD = Executors.newSingleThreadExecutor(task -> {
		Thread thread = new Thread(task, "Unlucky hidden terrain");
		thread.setDaemon(true);
		return thread;
	});

	/** What {@link #hides} last worked out: for this eye, this answer and these changes. */
	private static Vec3 asked;
	private static Answer askedAnswer;
	private static long askedChange;
	private static boolean holds;
	private static final List<double[]> OPENED = new ArrayList<>();

	private static final ArrayDeque<Change> CHANGES = new ArrayDeque<>();
	private static long changes, applied;
	private static Object level;
	private static View now, lastLook;
	private static Answer answer;
	private static volatile Answer arrived;
	private static volatile boolean judging;
	private static volatile int generation;
	private static float[] depth;
	private static View depthView;
	private static boolean active, failed;
	/** Of the eye in blocks per nanosecond, how much that changes, and how old an answer usually gets. */
	private static double speedX, speedY, speedZ, jerk, age = 30_000_000;

	private HiddenTerrain() {
	}

	/** Before Sodium collects what to draw. */
	public static void beforeDrawing(ChunkRenderMatrices matrices, double x, double y, double z, Iterator<ChunkRenderList> lists) {
		// Asked for in the last frame, but nobody drew the level the usual way.
		TerrainDepth.cancel();
		Object current = Minecraft.getInstance().level;
		boolean on = !failed && FastTerrain.culling() && !ParallelFrame.shadersActive() && current != null;
		if (!on || current != level) forget();
		level = current;
		HiddenThings.terrain = on && FastTerrain.things() ? HiddenTerrain::hides : null;
		if (!on) {
			if (active) while (lists.hasNext()) apply(lists.next(), null);
			active = false;
			return;
		}
		Matrix4f toScreen = new Matrix4f(matrices.projection()).mul(matrices.modelView());
		Vector4f eye = Cover.eye(new Matrix4f(toScreen).invert());
		if (!toScreen.isFinite() || !eye.isFinite()) {
			// The first frame after the game starts has a field of view of 0. Its eye would spoil the speed for good.
			forget();
			HiddenThings.terrain = null;
			while (lists.hasNext()) apply(lists.next(), null);
			active = false;
			return;
		}
		active = true;

		View before = now;
		now = new View(toScreen, x, y, z, x + eye.x, y + eye.y, z + eye.z,
				RenderSystem.getDevice().getDeviceInfo().isZZeroToOne(), changes, System.nanoTime());
		if (before != null) moved(before);

		List<ChunkRenderList> all = new ArrayList<>();
		while (lists.hasNext()) all.add(lists.next());
		if (arrived != null) {
			answer = arrived;
			arrived = null;
			age += (now.time - answer.view.time - age) * 0.2;
			CHANGES.removeIf(change -> change.number <= answer.view.change);
			applied = answer.view.change;
		}
		uncover();
		if (depth != null && !judging) judge(all);
		draw(all);
		look();
	}

	private static void moved(View before) {
		double passed = Math.max(1, now.time - before.time);
		double x = (now.eyeX - before.eyeX) / passed, y = (now.eyeY - before.eyeY) / passed, z = (now.eyeZ - before.eyeZ) / passed;
		double fresh = 1 - Math.exp(-passed / 10_000_000);
		double dx = x - speedX, dy = y - speedY, dz = z - speedZ;
		speedX += dx * fresh;
		speedY += dy * fresh;
		speedZ += dz * fresh;
		// Fades over a few answers: whoever just turned or stopped may do it again.
		jerk = Math.max(Math.sqrt(dx * dx + dy * dy + dz * dz) * fresh, jerk * Math.exp(-passed / 60_000_000));
	}

	/** Where the eye goes until the next answer is as old as this one is now. */
	private static Cover.Way way(View from) {
		double time = now.time - from.time + age + 2 * BUSY;
		double x = speedX * time, y = speedY * time, z = speedZ * time;
		return new Cover.Way(x, y, z, 0.01 + 0.1 * Math.sqrt(x * x + y * y + z * z) + jerk * time);
	}

	/** Leaves out what the last answer allows. */
	private static void draw(List<ChunkRenderList> all) {
		inView = skipped = 0;
		// 0 for the same view, 256 for around it, -1 for no answer that still holds
		int part = answer == null || showAll ? -1 : now.same(answer.view) ? 0 : now.on(answer.way, answer.view) ? SECTIONS : -1;
		IdentityHashMap<ChunkRenderList, byte[]> hidden = new IdentityHashMap<>();
		if (part >= 0) for (int i = 0; i < answer.lists.length; i++) hidden.put(answer.lists[i], answer.hidden[i]);
		for (ChunkRenderList list : all) {
			byte[] both = hidden.get(list);
			byte[] skip = both == null ? null : Arrays.copyOfRange(both, part, part + SECTIONS);
			apply(list, skip);
			inView += list.getSectionsWithGeometryCount();
			if (skip != null) for (byte directions : skip) if (directions == SectionCells.ALL) skipped++;
		}
	}

	private static void apply(ChunkRenderList list, byte[] skip) {
		SkippingList skipping = (SkippingList) list;
		if (Arrays.equals(skipping.unlucky$skipped(), skip)) return;
		skipping.unlucky$skip(skip);
		list.getRegion().clearAllCachedBatches();
	}

	/** Asks for the depth of this frame when it is time. */
	private static void look() {
		boolean still = lastLook != null && now.same(lastLook) && now.change == lastLook.change;
		if (lastLook != null && now.time - lastLook.time < (still ? STILL : BUSY) || !TerrainDepth.free()) return;
		View view = lastLook = now;
		int asked = generation;
		TerrainDepth.request(read -> {
			if (asked != generation) return;
			depth = read;
			depthView = view;
		});
	}

	private static void judge(List<ChunkRenderList> all) {
		float[] read = depth;
		View view = depthView;
		depth = null;
		int count = all.size();
		ChunkRenderList[] lists = all.toArray(new ChunkRenderList[0]);
		int[][] origins = new int[count][];
		long[][] sections = new long[count][];
		long[][][] cells = new long[count][][];
		for (int i = 0; i < count; i++) {
			RenderRegion region = lists[i].getRegion();
			origins[i] = new int[] {region.getChunkX(), region.getChunkY(), region.getChunkZ()};
			sections[i] = ((SkippingList) lists[i]).unlucky$geometry().clone();
			cells[i] = ((SectionCells.Region) region).unlucky$sectionCells().clone();
		}
		Cover.Way way = way(view);
		int asked = generation;
		judging = true;
		THREAD.execute(() -> {
			try {
				Answer done = judge(read, view, way, lists, origins, sections, cells);
				if (asked == generation) arrived = done;
			} catch (RuntimeException e) {
				failed = true;
				LOGGER.error("Can't tell which terrain is hidden, so all of it is drawn from now on", e);
			} finally {
				judging = false;
			}
		});
	}

	private static Answer judge(float[] depth, View view, Cover.Way way, ChunkRenderList[] lists, int[][] origins, long[][] sections, long[][][] cells) {
		Cover cover = new Cover(depth, view.toScreen, view.zeroToOne, way);
		float[] eye = {
				(float) (view.eyeX - view.cameraX + Math.min(0, way.x()) - way.off()), (float) (view.eyeX - view.cameraX + Math.max(0, way.x()) + way.off()),
				(float) (view.eyeY - view.cameraY + Math.min(0, way.y()) - way.off()), (float) (view.eyeY - view.cameraY + Math.max(0, way.y()) + way.off()),
				(float) (view.eyeZ - view.cameraZ + Math.min(0, way.z()) - way.off()), (float) (view.eyeZ - view.cameraZ + Math.max(0, way.z()) + way.off())};
		byte[][] hidden = new byte[lists.length][2 * SECTIONS];
		byte[] both = new byte[2];
		for (int i = 0; i < lists.length; i++) {
			for (int word = 0; word < 4; word++) {
				for (long left = sections[i][word]; left != 0; left &= left - 1) {
					int index = word << 6 | Long.numberOfTrailingZeros(left);
					float x = (float) ((origins[i][0] + LocalSectionIndex.unpackX(index)) * 16 - view.cameraX);
					float y = (float) ((origins[i][1] + LocalSectionIndex.unpackY(index)) * 16 - view.cameraY);
					float z = (float) ((origins[i][2] + LocalSectionIndex.unpackZ(index)) * 16 - view.cameraZ);
					SectionCells.judge(cover, cells[i][index], x, y, z, eye, both);
					hidden[i][index] = both[0];
					hidden[i][index + SECTIONS] = both[1];
				}
			}
		}
		return new Answer(view, cover, way, lists, origins, hidden);
	}

	/**
	 * Whether terrain hides all of a box in the world, for mobs and chests. Asked before the frame's
	 * terrain is known, so it goes by the last answer and by how the view bobbed in the last frame.
	 */
	private static boolean hides(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
		if (!active || answer == null || now == null || showAll || level != Minecraft.getInstance().level) return false;
		Vec3 camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
		if (!camera.equals(asked) || answer != askedAnswer || changes != askedChange) prepare(camera);
		if (!holds) return false;
		View view = answer.view;
		if (!answer.cover.box((float) (minX - view.cameraX), (float) (minY - view.cameraY), (float) (minZ - view.cameraZ),
				(float) (maxX - view.cameraX), (float) (maxY - view.cameraY), (float) (maxZ - view.cameraZ))
				|| !answer.cover.hiddenAround()) return false;
		if (!OPENED.isEmpty()) {
			double x = maxX - minX, y = maxY - minY, z = maxZ - minZ;
			double[] box = cone((minX + maxX) / 2, (minY + maxY) / 2, (minZ + maxZ) / 2, Math.sqrt(x * x + y * y + z * z) / 2);
			for (double[] opened : OPENED) if (overlap(opened, box)) return false;
		}
		things++;
		return true;
	}

	private static void prepare(Vec3 camera) {
		asked = camera;
		askedAnswer = answer;
		askedChange = changes;
		View view = answer.view;
		holds = answer.way.holds(camera.x + now.eyeX - now.cameraX - view.eyeX, camera.y + now.eyeY - now.cameraY - view.eyeY,
				camera.z + now.eyeZ - now.cameraZ - view.eyeZ);
		OPENED.clear();
		for (Change change : CHANGES) {
			if (change.number > view.change && !change.covered) OPENED.add(cone(change.x, change.y, change.z));
		}
		if (OPENED.size() > MANY) holds = false;
	}

	/** A section with something in it gets another shape, or goes away. */
	public static void changed(RenderRegion region, int index) {
		if (!active) return;
		byte[] skipped = ((SkippingList) region.getRenderList()).unlucky$skipped();
		// What wasn't in the picture covered nothing.
		boolean covered = skipped != null && skipped[index] == SectionCells.ALL;
		CHANGES.add(new Change(++changes, region.getChunkX() + LocalSectionIndex.unpackX(index),
				region.getChunkY() + LocalSectionIndex.unpackY(index), region.getChunkZ() + LocalSectionIndex.unpackZ(index), covered));
	}

	/** Terrain that changed since the picture was taken may have uncovered what is behind it. */
	private static void uncover() {
		if (answer == null) {
			CHANGES.removeIf(change -> lastLook != null && change.number <= lastLook.change && depth == null && !judging);
			return;
		}
		if (applied == changes) return;
		List<double[]> cones = new ArrayList<>();
		Set<Long> places = new HashSet<>();
		for (Change change : CHANGES) {
			if (change.number <= applied) continue;
			places.add(SectionPos.asLong(change.x, change.y, change.z));
			if (!change.covered) cones.add(cone(change.x, change.y, change.z));
		}
		if (cones.size() > MANY) {
			answer = null;
			applied = changes;
			return;
		}
		for (int i = 0; i < answer.lists.length; i++) {
			byte[] hidden = answer.hidden[i];
			int[] origin = answer.origins[i];
			for (int index = 0; index < SECTIONS; index++) {
				if ((hidden[index] | hidden[index + SECTIONS]) == 0) continue;
				int x = origin[0] + LocalSectionIndex.unpackX(index), y = origin[1] + LocalSectionIndex.unpackY(index),
						z = origin[2] + LocalSectionIndex.unpackZ(index);
				boolean open = places.contains(SectionPos.asLong(x, y, z));
				if (!open && !cones.isEmpty()) {
					double[] section = cone(x, y, z);
					for (int c = 0; c < cones.size() && !open; c++) open = overlap(cones.get(c), section);
				}
				if (open) hidden[index] = hidden[index + SECTIONS] = 0;
			}
		}
		applied = changes;
	}

	private static double[] cone(int sectionX, int sectionY, int sectionZ) {
		return cone(sectionX * 16 + 8, sectionY * 16 + 8, sectionZ * 16 + 8, RADIUS);
	}

	/** Direction, distance, sine and cosine of half the angle a ball takes up from here, and its radius. */
	private static double[] cone(double middleX, double middleY, double middleZ, double radius) {
		double x = middleX - now.eyeX, y = middleY - now.eyeY, z = middleZ - now.eyeZ;
		double distance = Math.sqrt(x * x + y * y + z * z);
		if (distance <= radius * 1.01) return new double[] {0, 0, 0, distance, 1, 0, radius};
		double sine = radius / distance;
		return new double[] {x / distance, y / distance, z / distance, distance, sine, Math.sqrt(1 - sine * sine), radius};
	}

	private static boolean overlap(double[] front, double[] back) {
		if (back[3] + back[6] + front[6] < front[3]) return false;
		if (front[5] == 0 || back[5] == 0) return true;
		return front[0] * back[0] + front[1] * back[1] + front[2] * back[2] >= front[5] * back[5] - front[4] * back[4];
	}

	private static void forget() {
		if (answer == null && arrived == null && now == null) return;
		generation++;
		answer = arrived = askedAnswer = null;
		now = lastLook = null;
		depth = null;
		CHANGES.clear();
		applied = changes;
		speedX = speedY = speedZ = jerk = 0;
	}
}
