package unlucky.performance.render.parallel;

import net.minecraft.client.model.geom.ModelPart;
import org.joml.Math;
import org.lwjgl.system.MemoryUtil;

/**
 * One cube of an animated model, in a form any thread can turn into vertices.
 *
 * <p>Glint and overlay layers only draw where the depth is equal, so the numbers have to
 * come out exactly as whoever draws the other layers gets them: the game or Sodium, which
 * round differently. A cube is therefore written the usual way a few times first and
 * compared bit for bit. One that differs is never written here.
 */
public final class CubeShape {
	public static final int VERTEX_SIZE = 36;
	/** A single pose can hide a difference in rounding. */
	private static final int CHECKS = 4;
	private static final int DOWN = 0, UP = 1, NORTH = 2, SOUTH = 3, WEST = 4, EAST = 5;
	/** By face; corners count 0–3 around the near side and 4–7 around the far one. */
	private static final int[][] CORNERS = {{5, 4, 0, 1}, {2, 3, 7, 6}, {1, 0, 3, 2}, {4, 5, 6, 7}, {0, 4, 7, 3}, {5, 1, 2, 6}};
	private static final int[] GAME_ORDER = {DOWN, UP, WEST, NORTH, EAST, SOUTH};
	private static final int[] SODIUM_ORDER = {DOWN, UP, EAST, NORTH, WEST, SOUTH};

	/** On {@link ModelPart.Cube}. */
	public interface Holder {
		CubeShape unlucky$shape();
	}

	private final ModelPart.Polygon[] polygons;
	private final boolean sodium;
	private final float x1, y1, z1, x2, y2, z2;
	private final int[] corners, normals;
	private final float[] uv;
	private int checks;
	private boolean unusable;

	/** @param faces one bit per direction, by its ordinal */
	public CubeShape(ModelPart.Polygon[] polygons, int faces, boolean mirror, boolean sodium,
			float x1, float y1, float z1, float x2, float y2, float z2) {
		this.polygons = polygons;
		this.sodium = sodium;
		this.x1 = (mirror ? x2 : x1) / 16;
		this.x2 = (mirror ? x1 : x2) / 16;
		this.y1 = y1 / 16;
		this.y2 = y2 / 16;
		this.z1 = z1 / 16;
		this.z2 = z2 / 16;
		int count = Integer.bitCount(faces), face = 0;
		corners = new int[count * 4];
		normals = new int[count];
		uv = new float[count * 8];
		for (int direction : sodium ? SODIUM_ORDER : GAME_ORDER) {
			if ((faces & 1 << direction) == 0) continue;
			for (int i = 0; i < 4; i++) corners[face * 4 + i] = CORNERS[direction][mirror ? 3 - i : i];
			normals[face++] = mirror && direction >= WEST ? WEST + EAST - direction : direction;
		}
		unusable = count == 0 || polygons.length != count;
	}

	/** Entity texture mods may give a cube other faces later on. */
	public boolean describes(ModelPart.Polygon[] current) {
		return polygons == current;
	}

	int vertices() {
		return corners.length;
	}

	boolean usable() {
		return !unusable;
	}

	boolean ready() {
		return checks >= CHECKS;
	}

	void reject() {
		unusable = true;
	}

	/** Compares vertices written the usual way with ours; the first ones also tell the texture coordinates. */
	void check(long written, long scratch, float[] matrices, int light, int overlay, int color, boolean trusted, float[] space) {
		int count = vertices();
		if (checks == 0) {
			for (int v = 0; v < count; v++) {
				uv[v * 2] = MemoryUtil.memGetFloat(written + (long) v * VERTEX_SIZE + 16);
				uv[v * 2 + 1] = MemoryUtil.memGetFloat(written + (long) v * VERTEX_SIZE + 20);
			}
		}
		write(scratch, matrices, 0, light, overlay, color, trusted, space);
		for (int v = 0; v < count; v++) {
			long a = written + (long) v * VERTEX_SIZE, b = scratch + (long) v * VERTEX_SIZE;
			for (int at = 0; at < 32; at += 4) {
				if (MemoryUtil.memGetInt(a + at) != MemoryUtil.memGetInt(b + at)) {
					unusable = true;
					return;
				}
			}
			// The normal only shades. Sodium keeps the last ones, so they may be one step off.
			for (int at = 32; at < 35; at++) {
				if (java.lang.Math.abs(MemoryUtil.memGetByte(a + at) - MemoryUtil.memGetByte(b + at)) > 1) {
					unusable = true;
					return;
				}
			}
		}
		checks++;
	}

	/**
	 * Writes all vertices.
	 *
	 * @param m at {@code o}: the twelve numbers of the pose by column, then the nine of the normal matrix
	 * @param space room for 24 numbers, one array per thread
	 */
	void write(long to, float[] m, int o, int light, int overlay, int color, boolean trusted, float[] space) {
		if (sodium) sodiumCorners(m, o, space);
		else gameCorners(m, o, space);
		int abgr = color & 0xFF00FF00 | color >> 16 & 0xFF | (color & 0xFF) << 16;
		for (int face = 0; face < normals.length; face++) {
			int normal = normal(m, o + 12, normals[face], trusted);
			for (int v = face * 4, end = v + 4; v < end; v++, to += VERTEX_SIZE) {
				int corner = corners[v] * 3;
				MemoryUtil.memPutFloat(to, space[corner]);
				MemoryUtil.memPutFloat(to + 4, space[corner + 1]);
				MemoryUtil.memPutFloat(to + 8, space[corner + 2]);
				MemoryUtil.memPutInt(to + 12, abgr);
				MemoryUtil.memPutFloat(to + 16, uv[v * 2]);
				MemoryUtil.memPutFloat(to + 20, uv[v * 2 + 1]);
				MemoryUtil.memPutInt(to + 24, overlay);
				MemoryUtil.memPutInt(to + 28, light);
				MemoryUtil.memPutInt(to + 32, normal);
			}
		}
	}

	/** Every corner on its own, as {@code Matrix4f.transformPosition} does it. */
	private void gameCorners(float[] m, int o, float[] out) {
		for (int c = 0; c < 8; c++) {
			float x = (c & 3) == 1 || (c & 3) == 2 ? x2 : x1, y = (c & 2) != 0 ? y2 : y1, z = c >= 4 ? z2 : z1;
			for (int row = 0; row < 3; row++) {
				out[c * 3 + row] = Math.fma(m[o + row], x, Math.fma(m[o + 3 + row], y, Math.fma(m[o + 6 + row], z, m[o + 9 + row])));
			}
		}
	}

	/** The first corner, and the others by adding edges to it. */
	private void sodiumCorners(float[] m, int o, float[] out) {
		float sx = x2 - x1, sy = y2 - y1, sz = z2 - z1;
		for (int row = 0; row < 3; row++) {
			float a = m[o + row], b = m[o + 3 + row], c = m[o + 6 + row];
			float ex = a * sx, ey = b * sy, ez = c * sz;
			float p0 = a * x1 + (b * y1 + (c * z1 + m[o + 9 + row]));
			float p1 = p0 + ex, p2 = p1 + ey, p3 = p0 + ey;
			out[row] = p0;
			out[3 + row] = p1;
			out[6 + row] = p2;
			out[9 + row] = p3;
			out[12 + row] = p0 + ez;
			out[15 + row] = p1 + ez;
			out[18 + row] = p2 + ez;
			out[21 + row] = p3 + ez;
		}
	}

	private static int normal(float[] m, int o, int direction, boolean trusted) {
		int column = o + (direction >= WEST ? 0 : direction <= UP ? 3 : 6);
		float sign = (direction & 1) == 0 ? -1 : 1;
		float x = m[column] * sign, y = m[column + 1] * sign, z = m[column + 2] * sign;
		if (!trusted) {
			float scale = Math.invsqrt(Math.fma(x, x, Math.fma(y, y, z * z)));
			x *= scale;
			y *= scale;
			z *= scale;
		}
		return pack(x) | pack(y) << 8 | pack(z) << 16;
	}

	private static int pack(float value) {
		return (int) (Math.clamp(-1f, 1f, value) * 127) & 0xFF;
	}
}
