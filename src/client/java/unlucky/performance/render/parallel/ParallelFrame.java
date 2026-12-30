package unlucky.performance.render.parallel;

import unlucky.performance.UnluckyPerformance;
import unlucky.performance.Features;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import unlucky.performance.feature.MultiThread;

/**
 * Spreads the pure arithmetic of a frame over several threads: vertices of items,
 * block models, mobs and particles, and the particles' positions and light.
 *
 * <p>Two whole frames cannot overlap. The game keeps one render state that drawing
 * clears, and Sodium, Iris and the entity texture mods keep static state across both
 * halves. So each loop is split and joined inside the frame, which adds no latency:
 * the render thread works along and waits, and nothing changes under the workers.
 * Animated models are still posed one after another, because every entity of a kind
 * shares one model; only the vertices that follow are spread ({@link ModelCubes}).
 *
 * <p>The result is appended in the original order, so the picture is the same. Shader
 * packs widen the vertices through static state, so with one on everything runs as usual.
 */
public final class ParallelFrame {
	private static final Logger LOGGER = UnluckyPerformance.LOGGER;
	/** Below these the hand-over costs more than it saves. */
	private static final int MIN_SUBMITS = 64;
	private static final int MIN_PARTICLES = 256;
	private static final int MIN_MOBS = 8;
	private static final int PARTICLE_BYTES = 4 * 28;
	/** Renderers that only read their submits. Text, models and custom geometry are not among them. */
	private static final Set<String> RENDERERS = Set.of(
			"net.minecraft.client.renderer.feature.ItemFeatureRenderer",
			"net.minecraft.client.renderer.feature.BlockModelFeatureRenderer",
			"net.caffeinemc.mods.sodium.client.render.frapi.render.ExtendedItemFeatureRenderer",
			"net.caffeinemc.mods.sodium.client.render.frapi.render.ExtendedBlockModelFeatureRenderer",
			"net.fabricmc.fabric.impl.client.indigo.renderer.render.ExtendedItemFeatureRenderer",
			"net.fabricmc.fabric.impl.client.indigo.renderer.render.ExtendedBlockModelFeatureRenderer");
	/** More slices than threads, so a slow slice does not leave the others idle. */
	private static final int SLICES = 2 * (FrameWorkers.MAX + 1);

	private static final VertexRecorder[] RECORDERS = new VertexRecorder[SLICES];
	private static final QuadParticleRenderState[] PARTICLES = new QuadParticleRenderState[SLICES];
	private static final ByteBufferBuilder[] PARTICLE_VERTICES = new ByteBufferBuilder[SLICES];
	/** One renderer per slice: they keep scratch objects in their fields. */
	private static final Map<Class<?>, RecordingRenderer[]> COPIES = new HashMap<>();
	private static final SingleQuadParticle[] NO_PARTICLES = new SingleQuadParticle[0];

	private static boolean failed;
	private static GroupAccess group;
	/** How often each kind of loop was split, for the tests. */
	public static int modelRuns, extractRuns, particleRuns;

	private ParallelFrame() {}

	/** Whether a shader pack is in use, which changes what a vertex looks like. */
	public static boolean shadersActive() {
		return Shaders.active();
	}

	private static MultiThread feature() {
		if (failed) return null;
		MultiThread feature = Features.MULTI_THREAD;
		return feature.working() && !Shaders.active() ? feature : null;
	}

	/** The group being prepared; it is created right before its vertices are built. */
	public static void group(GroupAccess created) {
		group = created;
	}

	/** Builds a group's vertices on several threads; false when the game has to do it itself. */
	public static boolean buildGroup(RenderTypeFeatureRenderer<?> renderer, FeatureFrameContext context, List<?> submits) {
		int size = submits.size();
		GroupAccess target = group;
		group = null;
		if (size < MIN_SUBMITS || target == null || !RENDERERS.contains(renderer.getClass().getName())) return false;
		MultiThread feature = feature();
		if (feature == null || !feature.models.get()) return false;
		int helpers = feature.threads.get();
		int slices = Math.min(2 * (helpers + 1), size / (MIN_SUBMITS / 4));
		try {
			RecordingRenderer[] copies = copies(renderer.getClass());
			boolean canReorder = target.unlucky$canReorder();
			for (int i = 0; i < slices; i++) {
				if (RECORDERS[i] == null) RECORDERS[i] = new VertexRecorder();
			}
			FrameWorkers.run(helpers, slices, i -> {
				VertexRecorder recorder = RECORDERS[i];
				recorder.begin(canReorder);
				copies[i].unlucky$record(recorder, context, submits.subList(size * i / slices, size * (i + 1) / slices));
				recorder.end();
			});
		} catch (Exception e) {
			for (int i = 0; i < slices; i++) if (RECORDERS[i] != null) RECORDERS[i].discard();
			fail(e);
			return false;
		}
		for (int i = 0; i < slices; i++) RECORDERS[i].mergeInto(target, context.stagedVertexBuffer());
		modelRuns++;
		return true;
	}

	/** Starts putting off the vertices of animated models; the number of helpers for {@link #finishMobs}, or 0 when off. */
	public static int beginMobs(RenderTypeFeatureRenderer<?> renderer, FeatureFrameContext context, List<?> submits) {
		if (renderer.getClass() != ModelFeatureRenderer.class || submits.size() < MIN_MOBS
				|| ByteOrder.nativeOrder() != ByteOrder.LITTLE_ENDIAN) return 0;
		MultiThread feature = feature();
		if (feature == null || !feature.mobs.get()) return 0;
		ModelCubes.begin(((StagedBufferAccess) context.stagedVertexBuffer()).unlucky$staging());
		return feature.threads.get();
	}

	public static void finishMobs(int helpers) {
		try {
			ModelCubes.finish(helpers);
		} catch (RuntimeException e) {
			fail(e);
		}
	}

	private static RecordingRenderer[] copies(Class<?> type) throws ReflectiveOperationException {
		RecordingRenderer[] copies = COPIES.get(type);
		if (copies == null) {
			Constructor<?> constructor = type.getDeclaredConstructor();
			constructor.setAccessible(true);
			copies = new RecordingRenderer[SLICES];
			for (int i = 0; i < SLICES; i++) copies[i] = (RecordingRenderer) constructor.newInstance();
			COPIES.put(type, copies);
		}
		return copies;
	}

	/** Fills the state from the particles in view on several threads; false when the game has to do it itself. */
	public static boolean extractParticles(Queue<SingleQuadParticle> queue, QuadParticleRenderState state,
			Frustum frustum, Camera camera, float partialTick) {
		if (queue.size() < MIN_PARTICLES) return false;
		MultiThread feature = feature();
		if (feature == null || !feature.particles.get()) return false;
		int helpers = feature.threads.get();
		SingleQuadParticle[] particles = queue.toArray(NO_PARTICLES);
		int slices = Math.min(2 * (helpers + 1), particles.length / (MIN_PARTICLES / 4));
		for (int i = 0; i < slices; i++) {
			if (PARTICLES[i] == null) PARTICLES[i] = new QuadParticleRenderState();
		}
		try {
			FrameWorkers.run(helpers, slices, i -> {
				int end = (int) ((long) particles.length * (i + 1) / slices);
				for (int p = (int) ((long) particles.length * i / slices); p < end; p++) {
					SingleQuadParticle particle = particles[p];
					if (((ParticlePosition) particle).unlucky$inFrustum(frustum)) particle.extract(PARTICLES[i], camera, partialTick);
				}
			});
		} catch (Exception e) {
			for (int i = 0; i < slices; i++) PARTICLES[i].clear();
			fail(e);
			return false;
		}
		for (int i = 0; i < slices; i++) ((ParticleAccess) state).unlucky$take(PARTICLES[i]);
		extractRuns++;
		return true;
	}

	/** Builds one particle layer's vertices on several threads; false when the game has to do it itself. */
	public static boolean buildParticles(QuadParticleRenderState particles, SingleQuadParticle.Layer layer,
			StagedVertexBuffer target, StagedVertexBuffer.Draw draw) {
		ParticleAccess.Storage storage = ((ParticleAccess) particles).unlucky$storage(layer);
		if (storage == null || storage.unlucky$count() < MIN_PARTICLES) return false;
		MultiThread feature = feature();
		if (feature == null || !feature.particles.get()) return false;
		if (DefaultVertexFormat.PARTICLE.getVertexSize() * 4 != PARTICLE_BYTES
				|| ByteOrder.nativeOrder() != ByteOrder.LITTLE_ENDIAN) return false;
		int count = storage.unlucky$count();
		int helpers = feature.threads.get();
		int slices = Math.min(2 * (helpers + 1), count / (MIN_PARTICLES / 4));
		float[] floats = storage.unlucky$floats();
		int[] ints = storage.unlucky$ints();
		ByteBufferBuilder.Result[] results = new ByteBufferBuilder.Result[slices];
		try {
			for (int i = 0; i < slices; i++) {
				if (PARTICLE_VERTICES[i] == null) PARTICLE_VERTICES[i] = new ByteBufferBuilder(1 << 16);
			}
			FrameWorkers.run(helpers, slices, i -> {
				int from = (int) ((long) count * i / slices), to = (int) ((long) count * (i + 1) / slices);
				writeParticles(PARTICLE_VERTICES[i].reserve((to - from) * PARTICLE_BYTES), floats, ints, from, to);
				results[i] = PARTICLE_VERTICES[i].build();
			});
		} catch (Exception e) {
			// Dropped, not closed: an earlier layer may still wait in them for its upload.
			Arrays.fill(PARTICLE_VERTICES, null);
			fail(e);
			return false;
		}
		for (int i = 0; i < slices; i++) {
			int vertices = results[i].size() / (PARTICLE_BYTES / 4);
			((StagedBufferAccess) target).unlucky$append(draw, new MeshData(results[i], new MeshData.DrawState(vertices,
					PrimitiveTopology.QUADS.indexCount(vertices), PrimitiveTopology.QUADS, IndexType.least(vertices))));
		}
		particleRuns++;
		return true;
	}

	/** The game's own corners and order. Sodium's version of this shares static scratch objects between threads. */
	private static void writeParticles(long pointer, float[] floats, int[] ints, int from, int to) {
		Quaternionf rotation = new Quaternionf();
		Vector3f corner = new Vector3f();
		for (int p = from; p < to; p++) {
			int f = p * 12;
			rotation.set(floats[f + 3], floats[f + 4], floats[f + 5], floats[f + 6]);
			int argb = ints[p * 2], light = ints[p * 2 + 1];
			int abgr = argb & 0xFF00FF00 | argb >> 16 & 0xFF | (argb & 0xFF) << 16;
			for (int c = 0; c < 4; c++) {
				corner.set(c < 2 ? 1 : -1, c == 1 || c == 2 ? 1 : -1, 0).rotate(rotation).mul(floats[f + 7])
						.add(floats[f], floats[f + 1], floats[f + 2]);
				MemoryUtil.memPutFloat(pointer, corner.x);
				MemoryUtil.memPutFloat(pointer + 4, corner.y);
				MemoryUtil.memPutFloat(pointer + 8, corner.z);
				MemoryUtil.memPutFloat(pointer + 12, floats[f + (c < 2 ? 9 : 8)]);
				MemoryUtil.memPutFloat(pointer + 16, floats[f + (c == 1 || c == 2 ? 10 : 11)]);
				MemoryUtil.memPutInt(pointer + 20, abgr);
				MemoryUtil.memPutInt(pointer + 24, light);
				pointer += 28;
			}
		}
	}

	private static void fail(Exception e) {
		failed = true;
		LOGGER.error("Building the frame on several threads failed; it stays off until the game restarts", e);
	}

	/** For the tests: as if the game had restarted. */
	static void forgetFailure() {
		failed = false;
	}

	public static boolean hasFailed() {
		return failed;
	}

	/** Whether an Iris shader pack is on. */
	public static boolean shadersOn() {
		return Shaders.active();
	}

	/** Iris through reflection: the client does not depend on it. */
	private static final class Shaders {
		private static final Method IN_USE;
		private static final Object API;

		static {
			Method inUse = null;
			Object api = null;
			if (FabricLoader.getInstance().isModLoaded("iris")) {
				try {
					Class<?> type = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
					api = type.getMethod("getInstance").invoke(null);
					inUse = type.getMethod("isShaderPackInUse");
				} catch (ReflectiveOperationException e) {
					LOGGER.warn("Iris is installed but does not say whether a shader pack is on", e);
				}
			}
			IN_USE = inUse;
			API = api;
		}

		static boolean active() {
			if (IN_USE == null) return FabricLoader.getInstance().isModLoaded("iris");
			try {
				return (boolean) IN_USE.invoke(API);
			} catch (ReflectiveOperationException e) {
				return true;
			}
		}
	}
}
