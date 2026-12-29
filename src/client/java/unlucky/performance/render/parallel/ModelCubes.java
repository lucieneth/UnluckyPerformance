package unlucky.performance.render.parallel;

import java.util.Arrays;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;

/**
 * Puts off the vertices of mobs, players and armour until a whole group has been posed.
 *
 * <p>All entities of a kind share one model, so posing has to stay in order on the render
 * thread. What a cube needs after that is only its matrix. The cube gets its place in the
 * buffer right away, in the usual order, and several threads fill the places in before
 * anything reads them. The buffer is only read when the whole frame is uploaded.
 */
public final class ModelCubes {
	private static final int NUMBERS = 21, SCRATCH_VERTICES = 24;
	/** Below this the hand-over costs more than it saves. */
	private static final int MIN_SPLIT = 48;
	private static final int SLICE = 32;
	private static float[] matrices = new float[NUMBERS * 512];
	/** Light, overlay, colour and whether the normal matrix keeps lengths. */
	private static int[] looks = new int[4 * 512];
	private static long[] places = new long[512];
	private static CubeShape[] shapes = new CubeShape[512];
	private static final float[] CHECK_MATRICES = new float[NUMBERS], CHECK_SPACE = new float[24];
	private static long scratch;
	private static ByteBufferBuilder bytes;
	private static boolean recording;
	private static int count;
	/** For the tests: groups split, cubes put off and cubes that could not be. */
	public static int runs, cubes, refused;

	/** For the tests: makes one slice of every split group fail before it writes anything. */
	static volatile boolean breakSlice;

	private ModelCubes() {}

	static void begin(ByteBufferBuilder target) {
		bytes = target;
		count = 0;
		recording = true;
	}

	/** Until {@link #resume}, cubes are written at once: somebody is going to read them. */
	public static boolean pause() {
		boolean was = recording;
		recording = false;
		return was;
	}

	public static void resume(boolean was) {
		recording = was;
	}

	/** Takes a cube over; false when it has to be written as usual. */
	public static boolean add(ModelPart.Cube cube, PoseStack.Pose pose, VertexConsumer builder, int light, int overlay, int color) {
		if (!recording || !(builder instanceof CubeTarget target) || target.unlucky$bytes() != bytes) return false;
		CubeShape shape = ((CubeShape.Holder) cube).unlucky$shape();
		if (!shape.usable() || !target.unlucky$takesEntities()) {
			refused++;
			return false;
		}
		boolean trusted = ((TrustedNormals) (Object) pose).unlucky$trustedNormals();
		if (!shape.ready()) {
			recording = false;
			try {
				check(shape, cube, pose, builder, target, light, overlay, color, trusted);
			} finally {
				recording = true;
			}
			return true;
		}
		int at = count;
		if (at == shapes.length) grow();
		places[at] = target.unlucky$reserve(shape.vertices()) - ((CubeTarget.Bytes) bytes).unlucky$start();
		shapes[at] = shape;
		copy(pose, matrices, at * NUMBERS);
		looks[at * 4] = light;
		looks[at * 4 + 1] = overlay;
		looks[at * 4 + 2] = color;
		looks[at * 4 + 3] = trusted ? 1 : 0;
		count = at + 1;
		return true;
	}

	private static void check(CubeShape shape, ModelPart.Cube cube, PoseStack.Pose pose, VertexConsumer builder, CubeTarget target,
			int light, int overlay, int color, boolean trusted) {
		int before = target.unlucky$written();
		cube.compile(pose, builder, light, overlay, color);
		int written = target.unlucky$written() - before;
		if (written != shape.vertices() || written > SCRATCH_VERTICES || !target.unlucky$takesEntities()) {
			shape.reject();
			return;
		}
		if (scratch == 0) scratch = MemoryUtil.nmemAllocChecked(SCRATCH_VERTICES * CubeShape.VERTEX_SIZE);
		copy(pose, CHECK_MATRICES, 0);
		shape.check(target.unlucky$last() - (long) (written - 1) * CubeShape.VERTEX_SIZE, scratch, CHECK_MATRICES,
				light, overlay, color, trusted, CHECK_SPACE);
	}

	/** Writes everything put off since {@link #begin}. Must be called whatever happened in between. */
	static void finish(int helpers) {
		recording = false;
		int total = count;
		count = 0;
		if (total == 0) {
			bytes = null;
			return;
		}
		long start = ((CubeTarget.Bytes) bytes).unlucky$start();
		bytes = null;
		cubes += total;
		if (total < MIN_SPLIT) {
			write(start, 0, total);
		} else {
			int slices = (total + SLICE - 1) / SLICE;
			try {
				FrameWorkers.run(helpers, slices, i -> {
					if (breakSlice && i == 1) throw new IllegalStateException("Broken by a test");
					write(start, i * SLICE, Math.min(total, (i + 1) * SLICE));
				});
				runs++;
			} catch (RuntimeException e) {
				// The places are already taken, so they have to be filled whatever happened.
				write(start, 0, total);
				throw e;
			}
		}
	}

	private static void write(long start, int from, int to) {
		float[] space = new float[24];
		for (int i = from; i < to; i++) {
			shapes[i].write(start + places[i], matrices, i * NUMBERS, looks[i * 4], looks[i * 4 + 1], looks[i * 4 + 2],
					looks[i * 4 + 3] != 0, space);
		}
	}

	private static void grow() {
		int size = shapes.length * 2;
		matrices = Arrays.copyOf(matrices, size * NUMBERS);
		looks = Arrays.copyOf(looks, size * 4);
		places = Arrays.copyOf(places, size);
		shapes = Arrays.copyOf(shapes, size);
	}

	private static void copy(PoseStack.Pose pose, float[] to, int o) {
		Matrix4f m = pose.pose();
		to[o] = m.m00();
		to[o + 1] = m.m01();
		to[o + 2] = m.m02();
		to[o + 3] = m.m10();
		to[o + 4] = m.m11();
		to[o + 5] = m.m12();
		to[o + 6] = m.m20();
		to[o + 7] = m.m21();
		to[o + 8] = m.m22();
		to[o + 9] = m.m30();
		to[o + 10] = m.m31();
		to[o + 11] = m.m32();
		Matrix3f n = pose.normal();
		to[o + 12] = n.m00;
		to[o + 13] = n.m01;
		to[o + 14] = n.m02;
		to[o + 15] = n.m10;
		to[o + 16] = n.m11;
		to[o + 17] = n.m12;
		to[o + 18] = n.m20;
		to[o + 19] = n.m21;
		to[o + 20] = n.m22;
	}

	/** On {@link PoseStack.Pose}. */
	public interface TrustedNormals {
		boolean unlucky$trustedNormals();
	}
}
