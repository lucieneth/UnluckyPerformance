package unlucky.performance.render.cache;

import unlucky.performance.UnluckyPerformance;
import unlucky.performance.Features;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.ItemFrameRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import unlucky.performance.feature.GeometryCache;
import unlucky.performance.feature.ItemFrames;
import unlucky.performance.render.parallel.ParallelFrame;

/**
 * Answers "is this item frame in view" and "what does it look like" without asking the
 * game about every frame on every drawn frame.
 *
 * <p>The answers are the same ones the game gives. Frames in one 16-block section share
 * the test against the view when the section is wholly inside or outside it, and share
 * Sodium's question whether their sections can be seen. What a frame looks like is kept
 * for 50 ms and dropped at once when its item, rotation or place changes.
 *
 * <p>Anything unusual goes the game's own way: for glowing frames, for the frame under the crosshair and, for the look, frames with maps.
 */
public final class FrameLookup {
	private static final int REFRESH_MILLIS = 50;
	private static final int MAX_SECTIONS = 4096;
	/** How far a frame may reach out of the section it hangs in. */
	private static final int REACH = 2;

	private static final Long2ObjectOpenHashMap<Section> SECTIONS = new Long2ObjectOpenHashMap<>();
	private static final Map<SightKey, Sight> SIGHTS = new HashMap<>();

	private static boolean active, quick, limitsKnown;
	private static ItemFrames.Limits limits;
	private static int pass;
	private static Frustum frustum;
	private static double viewDistanceSq, minY, maxY;
	private static long millis;
	private static Object model;
	private static int models;
	/** For the tests. */
	public static int answered, reused;

	private FrameLookup() {}

	/** The same place in the world for everything inside it. */
	static final class Section {
		final BoundingBox box;
		int pass, result;

		Section(int x, int y, int z) {
			box = new BoundingBox(x - REACH, y - REACH, z - REACH, x + 15 + REACH, y + 15 + REACH, z + 15 + REACH);
		}
	}

	/** Sodium's answer, which depends only on the sections a box touches. */
	static final class Sight {
		int pass;
		boolean visible;
	}

	private record SightKey(int x1, int y1, int z1, int x2, int y2, int z2) {}

	// ---- one pass over the entities ----

	public static void begin(Frustum view) {
		pass++;
		active = true;
		frustum = view;
		answered = reused = 0;
		limitsKnown = false;
		ItemFrames cull = Features.ITEM_FRAMES;
		limits = cull.isEnabled() ? cull.limits() : null;
		GeometryCache cache = Features.GEOMETRY_CACHE;
		quick = cache.working() && cache.quick.get() && !ParallelFrame.shadersActive()
				&& Sodium.usable();
		if (!quick) return;
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		minY = level.getMinY() + 0.5;
		maxY = level.getMaxY() - 0.5;
		millis = System.nanoTime() / 1_000_000;
		Object now = mc.getModelManager().getBlockModelSet().get(
				net.minecraft.client.resources.model.BlockStateDefinitions.getItemFrameFakeState(false, false));
		if (model != now) {
			// A resource reload: every kept look points to old models.
			model = now;
			models++;
		}
		if (SECTIONS.size() > MAX_SECTIONS) SECTIONS.clear();
		if (SIGHTS.size() > MAX_SECTIONS) SIGHTS.clear();
	}

	public static void end() {
		active = quick = false;
		frustum = null;
	}

	/** Whether ItemFrames leaves this frame out. */
	public static boolean culled(ItemFrame frame, double x, double y, double z) {
		if (!active) return Features.ITEM_FRAMES.cull(frame, x, y, z);
		if (limits == null) return false;
		double dx = frame.getX() - x, dy = frame.getY() - y, dz = frame.getZ() - z;
		double distanceSq = dx * dx + dy * dy + dz * dz;
		if (distanceSq <= limits.nearestSq()) return false;
		StillFrame still = ((StillFrame.Holder) frame).unlucky$still();
		ItemStack item = frame.getItem();
		if (still.item != item) {
			still.item = item;
			still.map = item.has(DataComponents.MAP_ID);
		}
		return limits.cull(distanceSq, item.isEmpty(), still.map);
	}

	/**
	 * The collector for a frame close to where ItemFrames cuts it off, otherwise the given one.
	 * Worked out while drawing: kept looks are older than the camera. Outlined frames never fade.
	 */
	public static SubmitNodeCollector fading(ItemFrameRenderState state, Vec3 camera, SubmitNodeCollector collector) {
		if (limits == null) return collector;
		double dx = state.x - camera.x, dy = state.y - camera.y, dz = state.z - camera.z;
		double distanceSq = dx * dx + dy * dy + dz * dz;
		if (distanceSq <= limits.solidSq() || state.outlineColor != 0) return collector;
		boolean map = state.mapId != null;
		int alpha = (int) Math.round(255 * limits.shown(distanceSq, !map && state.item.isEmpty(), map));
		return alpha >= 255 ? collector : new FadingCollector(collector, collector, alpha);
	}

	// ---- in view ----

	/** 1 when the game would draw this frame, 0 when not, -1 when the game has to be asked. */
	public static int visible(ItemFrame frame, Frustum view, double x, double y, double z) {
		if (!quick || view != frustum || special(frame)) return -1;
		StillFrame still = ((StillFrame.Holder) frame).unlucky$still();
		AABB box = frame.getBoundingBox();
		if (still.box != box) place(still, frame, box);
		if (still.section == null) return -1;
		// The game sets the view distance after the pass has begun, so it is read with the first frame.
		if (!limitsKnown) {
			double distance = 16.0 * 64.0 * Entity.getViewScale();
			viewDistanceSq = distance * distance;
			limitsKnown = true;
		}
		answered++;
		double dx = frame.getX() - x, dy = frame.getY() - y, dz = frame.getZ() - z;
		if (!(dx * dx + dy * dy + dz * dz < viewDistanceSq)) return 0;

		Section section = still.section;
		if (section.pass != pass) {
			section.pass = pass;
			section.result = frustum.cubeInFrustum(section.box);
		}
		if (section.result != -2 && (section.result != -1 || !frustum.isVisible(still.tested))) return 0;

		Sight sight = still.sight;
		if (sight.pass != pass) {
			sight.pass = pass;
			sight.visible = Sodium.visible(box);
		}
		return sight.visible ? 1 : 0;
	}

	private static boolean special(ItemFrame frame) {
		return frame.isCurrentlyGlowing() || frame.isCustomNameVisible()
				|| Minecraft.getInstance().levelRenderer.entityRenderDispatcher().crosshairPickEntity == frame;
	}

	private static void place(StillFrame still, ItemFrame frame, AABB box) {
		still.box = box;
		still.section = null;
		// Sodium has its own rule for what is above or below the world.
		if (box.hasNaN() || box.getSize() == 0 || box.maxY < minY || box.minY > maxY) return;
		AABB tested = box.inflate(0.5);
		BlockPos pos = frame.blockPosition();
		long key = SectionPos.asLong(pos);
		Section section = SECTIONS.get(key);
		if (section == null) {
			section = new Section(pos.getX() & ~15, pos.getY() & ~15, pos.getZ() & ~15);
			SECTIONS.put(key, section);
		}
		BoundingBox around = section.box;
		if (tested.minX < around.minX() || tested.minY < around.minY() || tested.minZ < around.minZ()
				|| tested.maxX > around.maxX() + 1 || tested.maxY > around.maxY() + 1 || tested.maxZ > around.maxZ() + 1) {
			return;
		}
		still.tested = tested;
		still.sight = SIGHTS.computeIfAbsent(new SightKey(low(box.minX), low(box.minY), low(box.minZ),
				high(box.maxX), high(box.maxY), high(box.maxZ)), k -> new Sight());
		still.section = section;
	}

	private static int low(double at) {
		return Mth.floor(at - 0.5) >> 4;
	}

	private static int high(double at) {
		return Mth.floor(at + 0.5) >> 4;
	}

	// ---- the look ----

	/** What this frame looked like a moment ago, or null when it has to be worked out. */
	public static EntityRenderState look(ItemFrame frame) {
		if (!quick || special(frame)) return null;
		StillFrame still = ((StillFrame.Holder) frame).unlucky$still();
		if (still.state == null || still.stateModels != models || still.statePeriod != period(frame)
				|| still.stateItem != frame.getItem() || still.stateBox != frame.getBoundingBox()
				|| still.stateRotation != frame.getRotation()) {
			return null;
		}
		reused++;
		return still.state;
	}

	public static void keep(ItemFrame frame, EntityRenderState made) {
		StillFrame still = ((StillFrame.Holder) frame).unlucky$still();
		// A map's texture can be replaced at any time, so its look is never kept.
		if (!quick || special(frame) || made.outlineColor != 0 || made.nameTag != null
				|| !(made instanceof ItemFrameRenderState state) || state.mapId != null) {
			still.state = null;
			return;
		}
		still.state = made;
		still.stateModels = models;
		still.statePeriod = period(frame);
		still.stateItem = frame.getItem();
		still.stateBox = frame.getBoundingBox();
		still.stateRotation = frame.getRotation();
	}

	/** Spread out, so the frames are not all worked out again at the same moment. */
	private static long period(ItemFrame frame) {
		return (millis + Math.floorMod(frame.getId() * 31, REFRESH_MILLIS)) / REFRESH_MILLIS;
	}

	// ---- Sodium ----

	/** Sodium is not there when the client is compiled, so it is found by name. */
	private static final class Sodium {
		private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("sodium");
		private static final MethodHandle INSTANCE, IS_BOX_VISIBLE, USES_CULLING;

		static {
			MethodHandle instance = null, visible = null, culling = null;
			if (LOADED) {
				try {
					Class<?> type = Class.forName("net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer");
					MethodHandles.Lookup lookup = MethodHandles.lookup();
					Class<?> d = double.class;
					instance = lookup.findStatic(type, "instanceNullable", MethodType.methodType(type))
							.asType(MethodType.methodType(Object.class));
					visible = lookup.findVirtual(type, "isBoxVisible", MethodType.methodType(boolean.class, d, d, d, d, d, d))
							.asType(MethodType.methodType(boolean.class, Object.class, d, d, d, d, d, d));
					Field field = type.getDeclaredField("useEntityCulling");
					field.setAccessible(true);
					culling = lookup.unreflectGetter(field).asType(MethodType.methodType(boolean.class, Object.class));
				} catch (ReflectiveOperationException | RuntimeException e) {
					instance = null;
					UnluckyPerformance.LOGGER.warn("GeometryCache: this Sodium is not known, item frames are checked one by one", e);
				}
			}
			INSTANCE = instance;
			IS_BOX_VISIBLE = visible;
			USES_CULLING = culling;
		}

		static boolean usable() {
			return !LOADED || INSTANCE != null;
		}

		static boolean visible(AABB box) {
			if (!LOADED) return true;
			try {
				Object renderer = (Object) INSTANCE.invokeExact();
				if (renderer == null || !(boolean) USES_CULLING.invokeExact(renderer)) return true;
				return (boolean) IS_BOX_VISIBLE.invokeExact(renderer, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
			} catch (RuntimeException | Error e) {
				throw e;
			} catch (Throwable e) {
				throw new IllegalStateException(e);
			}
		}
	}
}
