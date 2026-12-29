package unlucky.performance.render.cache;

import unlucky.performance.Features;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.resources.model.BlockStateDefinitions;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Unit;

import unlucky.performance.feature.GeometryCache;
import unlucky.performance.render.parallel.ParallelFrame;

/**
 * Keeps what the game works out again every frame although nothing changed: the model of
 * an item frame, the other half of a chest and the vertices of models that stand still.
 *
 * <p>Vertices are kept without the model's place in the world, which changes with every
 * step of the camera. Drawing a kept model copies them and adds that place. Anything
 * that decides the vertices is part of the key, so a change simply misses the cache.
 */
public final class RenderCache {
	private static final int MAX_MODELS = 4096;
	private static final int SWEEP_EVERY = 256;
	private static final int UNUSED_FRAMES = 1024;
	private static final int LOOKUP_MILLIS = 50;

	private static final Map<Key, Entry> MODELS = new HashMap<>();
	/** Models met once. Only one that comes back the same in the next frame is kept, so spinning things are not. */
	private static Map<Key, Boolean> seen = new HashMap<>(), seenBefore = new HashMap<>();
	private static final Key LOOKUP = new Key();
	private static final BlockModelRenderState[] FRAMES = new BlockModelRenderState[4];
	private static final BlockModel[] FRAME_MODELS = new BlockModel[4];

	private static boolean models, frames, chests;
	private static int frame;
	private static long millis;
	/** How often each cache answered, for the tests. */
	public static int modelHits, frameHits, chestHits;
	/** Chests, signs and others that the last frame drew one by one. */
	public static int blockEntities;

	private RenderCache() {}

	/** Once per drawn world. The switches are read here, not for every model. */
	public static void nextFrame() {
		GeometryCache feature = Features.GEOMETRY_CACHE;
		boolean on = feature.working() && !ParallelFrame.shadersActive();
		models = on && feature.models.get();
		frames = on && feature.frames.get();
		chests = on && feature.chests.get();
		millis = System.nanoTime() / 1_000_000;
		frame++;
		Map<Key, Boolean> old = seenBefore;
		seenBefore = seen;
		seen = old;
		seen.clear();
		TerrainChests.nextFrame();
		if (!models) clearModels();
		else if (frame % SWEEP_EVERY == 0) sweep();
	}

	private static void clearModels() {
		if (MODELS.isEmpty()) return;
		for (Entry entry : MODELS.values()) entry.free();
		MODELS.clear();
	}

	private static void sweep() {
		for (Iterator<Entry> it = MODELS.values().iterator(); it.hasNext();) {
			Entry entry = it.next();
			if (frame - entry.used > UNUSED_FRAMES) {
				entry.free();
				it.remove();
			}
		}
	}

	// ---- item frames ----

	/** The resolved model shared by all frames of a kind, or null when the game has to resolve it. */
	public static BlockModelRenderState itemFrame(BlockModelResolver resolver, boolean glowing, boolean map) {
		if (!frames) return null;
		int kind = (glowing ? 1 : 0) | (map ? 2 : 0);
		BlockModel model = Minecraft.getInstance().getModelManager().getBlockModelSet()
				.get(BlockStateDefinitions.getItemFrameFakeState(glowing, map));
		if (FRAMES[kind] == null || FRAME_MODELS[kind] != model) {
			BlockModelRenderState state = new BlockModelRenderState();
			resolver.updateForItemFrame(state, glowing, map);
			FRAMES[kind] = state;
			// A resource reload replaces the model, and with it this one.
			FRAME_MODELS[kind] = model;
		}
		frameHits++;
		return FRAMES[kind];
	}

	/** Whether clearing or refilling this state would change every frame on screen. */
	public static boolean isShared(BlockModelRenderState state) {
		for (BlockModelRenderState shared : FRAMES) if (shared == state) return true;
		return false;
	}

	// ---- chests ----

	/** Which period a chest is in, or -1 when off. Spread out, so they do not all look around in the same frame. */
	public static long chestPeriod(BlockPos pos) {
		return chests ? (millis + Math.floorMod(pos.hashCode(), LOOKUP_MILLIS)) / LOOKUP_MILLIS : -1;
	}

	// ---- models ----

	/** The place for this model's vertices, or null when it has to be drawn as usual. */
	public static Entry find(ModelFeatureRenderer.Submit<?> submit) {
		if (!models || submit.sheetedDecalPose() != null || !(submit.uvMapping() instanceof TextureAtlasSprite)) return null;
		// Made anew for every pot on every frame, so it would never be found again.
		if (submit.model() instanceof Model.Simple) return null;
		Object state = submit.state();
		int pose;
		if (state == Unit.INSTANCE) pose = 0;
		else if (state instanceof Float f && (f == 0 || f == 1)) pose = f == 0 ? 1 : 2;
		else return null;
		LOOKUP.set(submit, pose);
		Entry entry = MODELS.get(LOOKUP);
		if (entry == null) {
			if (!seenBefore.containsKey(LOOKUP)) {
				seen.put(new Key(LOOKUP), Boolean.TRUE);
				return null;
			}
			if (MODELS.size() >= MAX_MODELS) clearModels();
			entry = new Entry();
			entry.unusable = !canKeep(submit);
			MODELS.put(new Key(LOOKUP), entry);
		}
		entry.used = frame;
		return entry.unusable ? null : entry;
	}

	private static boolean canKeep(ModelFeatureRenderer.Submit<?> submit) {
		Matrix4f pose = submit.pose().pose();
		// Models from resource packs (EMF) use their own parts and may move on their own.
		return submit.model().root().getClass() == ModelPart.class
				&& submit.renderType().canConsolidateConsecutiveGeometry()
				&& pose.m03() == 0 && pose.m13() == 0 && pose.m23() == 0 && pose.m33() == 1;
	}

	/** Draws the model, from its kept vertices once there are some. */
	public static void draw(Entry entry, PoseStack.Pose pose, VertexAccess target, Runnable original) {
		if (entry.vertices != 0 && entry.vertexSize == target.unlucky$vertexSize()) {
			move(target.unlucky$append(entry.vertices, entry.count), entry.count, entry.vertexSize, pose.pose());
			modelHits++;
			return;
		}
		int before = target.unlucky$count();
		if (!entry.checked) {
			original.run();
			// Another texture, or a second pass for glowing parts, would have gone to another builder.
			entry.checked = true;
			entry.unusable = !target.unlucky$complete() || target.unlucky$count() == before;
			return;
		}
		Matrix4f matrix = pose.pose();
		float x = matrix.m30(), y = matrix.m31(), z = matrix.m32();
		matrix.setTranslation(0, 0, 0);
		try {
			original.run();
		} finally {
			matrix.setTranslation(x, y, z);
		}
		int count = target.unlucky$count() - before;
		if (!target.unlucky$complete() || count <= 0) {
			entry.unusable = true;
			return;
		}
		int size = target.unlucky$vertexSize();
		long first = target.unlucky$lastVertex() - (long) (count - 1) * size;
		entry.keep(first, count, size);
		move(first, count, size, matrix);
	}

	/** The position is the first element of every vertex format with one. */
	private static void move(long vertices, int count, int size, Matrix4f pose) {
		float x = pose.m30(), y = pose.m31(), z = pose.m32();
		for (long at = vertices, end = vertices + (long) count * size; at < end; at += size) {
			MemoryUtil.memPutFloat(at, MemoryUtil.memGetFloat(at) + x);
			MemoryUtil.memPutFloat(at + 4, MemoryUtil.memGetFloat(at + 4) + y);
			MemoryUtil.memPutFloat(at + 8, MemoryUtil.memGetFloat(at + 8) + z);
		}
	}

	public static int size() {
		return MODELS.size();
	}

	public static final class Entry {
		private long vertices;
		private int count, vertexSize, used;
		private boolean checked, unusable;

		private void keep(long from, int count, int size) {
			free();
			vertices = MemoryUtil.nmemAllocChecked((long) count * size);
			MemoryUtil.memCopy(from, vertices, (long) count * size);
			this.count = count;
			vertexSize = size;
		}

		private void free() {
			if (vertices != 0) MemoryUtil.nmemFree(vertices);
			vertices = 0;
		}
	}

	/** Everything the vertices depend on, except where the model stands. */
	private static final class Key {
		private Object model, sprite, type;
		private int state, light, overlay, tint, hash;
		private final float[] turn = new float[18];

		private Key() {}

		private Key(Key from) {
			model = from.model;
			sprite = from.sprite;
			type = from.type;
			state = from.state;
			light = from.light;
			overlay = from.overlay;
			tint = from.tint;
			hash = from.hash;
			System.arraycopy(from.turn, 0, turn, 0, turn.length);
		}

		private void set(ModelFeatureRenderer.Submit<?> submit, int state) {
			model = submit.model();
			sprite = submit.uvMapping();
			type = submit.renderType();
			this.state = state;
			light = submit.lightCoords();
			overlay = submit.overlayCoords();
			tint = submit.tintedColor();
			Matrix4f m = submit.pose().pose();
			Matrix3f n = submit.pose().normal();
			float[] t = turn;
			t[0] = m.m00(); t[1] = m.m01(); t[2] = m.m02();
			t[3] = m.m10(); t[4] = m.m11(); t[5] = m.m12();
			t[6] = m.m20(); t[7] = m.m21(); t[8] = m.m22();
			t[9] = n.m00(); t[10] = n.m01(); t[11] = n.m02();
			t[12] = n.m10(); t[13] = n.m11(); t[14] = n.m12();
			t[15] = n.m20(); t[16] = n.m21(); t[17] = n.m22();
			int h = System.identityHashCode(model);
			h = h * 31 + System.identityHashCode(sprite);
			h = h * 31 + light;
			h = h * 31 + tint;
			h = h * 31 + state;
			for (int i = 0; i < 9; i++) h = h * 31 + Float.floatToRawIntBits(t[i]);
			// Quarter turns differ only in high bits, which a hash map would drop.
			hash = h ^ h >>> 15;
		}

		@Override
		public int hashCode() {
			return hash;
		}

		@Override
		public boolean equals(Object other) {
			if (!(other instanceof Key key) || hash != key.hash || model != key.model || sprite != key.sprite || type != key.type
					|| state != key.state || light != key.light || overlay != key.overlay || tint != key.tint) return false;
			for (int i = 0; i < turn.length; i++) if (turn[i] != key.turn[i]) return false;
			return true;
		}
	}
}
