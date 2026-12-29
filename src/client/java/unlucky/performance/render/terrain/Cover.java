package unlucky.performance.render.terrain;

import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Decides from the depth of one picture which boxes are behind something solid. Has no ties to the
 * game, so it can work on another thread.
 *
 * <p>Whether something is hidden depends on where the eye is, not on where it looks. So there are two
 * answers: {@link #hiddenNow} for exactly this picture, and {@link #hiddenAround} for as long as the
 * eye stays on its {@link Way}, however the head turns.
 */
final class Cover {
	private static final int W = TerrainDepth.WIDTH, H = TerrainDepth.HEIGHT;
	/** How far off its way the eye may be, in tiles as a power of two. */
	private static final int LEVELS = 4;
	/** Something that crosses more of the picture than this covers nothing for long. */
	private static final float LONG = 48;
	/** A tile is about 8 pixels wide; less than one pixel can't be seen to open. */
	private static final float NOTHING = 0.125f;
	/** Closer than this in front of the camera there is no meaningful place on the picture. */
	private static final float CLOSE = 0.05f;

	/**
	 * Where the eye may go: from its place in the picture straight ahead by x, y and z, and off that
	 * line by {@code off}, all in blocks.
	 */
	record Way(double x, double y, double z, double off) {
		/** Whether the eye is still on it after moving by this much. */
		boolean holds(double byX, double byY, double byZ) {
			double length = x * x + y * y + z * z;
			double part = length == 0 ? 0 : Math.clamp((byX * x + byY * y + byZ * z) / length, 0, 1);
			double dx = byX - part * x, dy = byY - part * y, dz = byZ - part * z;
			return dx * dx + dy * dy + dz * dz <= off * off;
		}
	}

	private final Matrix4f toScreen;
	private final boolean zeroToOne;
	private final float[] far = new float[W * H], around = new float[W * H];
	private final Vector4f at = new Vector4f();
	private int x0, y0, x1, y1;
	private float nearest;
	private boolean inside;

	/**
	 * @param depth farthest and nearest depth of each tile in turns; 1 is close, 0 is the sky
	 * @param toScreen from blocks around the camera to the picture
	 * @param way where the eye may move
	 */
	Cover(float[] depth, Matrix4f toScreen, boolean zeroToOne, Way way) {
		this.toScreen = toScreen;
		this.zeroToOne = zeroToOne;
		for (int i = 0; i < far.length; i++) far[i] = depth[2 * i];
		widenGaps(depth, way);
	}

	/**
	 * What is close moves across the picture when the eye does, and uncovers what is beside it. So
	 * each tile only covers as much as the farthest tile that could take its place meanwhile.
	 */
	private void widenGaps(float[] depth, Way way) {
		Matrix4f toWorld = new Matrix4f(toScreen).invert();
		Vector4f move = new Vector4f((float) way.x, (float) way.y, (float) way.z, 0).mul(toScreen);
		float off = (float) way.off * Math.max(W / 2f * length(toScreen.m00(), toScreen.m10(), toScreen.m20()),
				H / 2f * length(toScreen.m01(), toScreen.m11(), toScreen.m21()));

		float[][] levels = new float[LEVELS + 1][];
		levels[0] = farthest(far, 1);
		for (int l = 1; l <= LEVELS; l++) levels[l] = farthest(levels[l - 1], 1 << l - 1);
		for (int y = 0; y < H; y++) {
			float upward = (y + 0.5f) / H * 2 - 1;
			for (int x = 0; x < W; x++) {
				int i = y * W + x;
				float nearest = depth[2 * i + 1], sideways = (x + 0.5f) / W * 2 - 1;
				float d = zeroToOne ? nearest : nearest * 2 - 1;
				// How far in front of the camera the nearest thing in this tile is, now and at the end.
				float inverse = toWorld.m03() * sideways + toWorld.m13() * upward + toWorld.m23() * d + toWorld.m33();
				float ahead = inverse <= 0 ? Float.MAX_VALUE : 1 / inverse, then = ahead - Math.max(0, move.w);
				// Stays 0, the sky, when it ends up beside or behind the camera.
				if (then < CLOSE) continue;
				float acrossX = inverse <= 0 ? 0 : ((sideways * ahead - move.x) / (ahead - move.w) - sideways) * W / 2;
				float acrossY = inverse <= 0 ? 0 : ((upward * ahead - move.y) / (ahead - move.w) - upward) * H / 2;
				float across = Math.max(Math.abs(acrossX), Math.abs(acrossY)), beside = off / then;
				if (across + beside <= NOTHING) {
					around[i] = far[i];
					continue;
				}
				int level = 0;
				while (level <= LEVELS && 1 << level < beside) level++;
				if (level > LEVELS || across > LONG) continue;
				// Its place is taken by what comes from the opposite side.
				float[] map = levels[level];
				int steps = (int) Math.ceil(across / (1 << level));
				float cover = map[i];
				for (int n = 1; n <= steps && cover > 0; n++) {
					int fromX = Math.round(x - acrossX * n / steps), fromY = Math.round(y - acrossY * n / steps);
					cover = fromX < 0 || fromY < 0 || fromX >= W || fromY >= H ? 0 : Math.min(cover, map[fromY * W + fromX]);
				}
				around[i] = cover;
			}
		}
	}

	/** Every tile becomes the farthest of the nine that are {@code step} apart around it. */
	private static float[] farthest(float[] from, int step) {
		float[] rows = new float[W * H], out = new float[W * H];
		for (int y = 0; y < H; y++) {
			for (int x = 0; x < W; x++) {
				int i = y * W + x;
				rows[i] = Math.min(from[i], Math.min(x >= step ? from[i - step] : 0, x + step < W ? from[i + step] : 0));
			}
		}
		for (int y = 0; y < H; y++) {
			for (int x = 0; x < W; x++) {
				int i = y * W + x;
				out[i] = Math.min(rows[i], Math.min(y >= step ? rows[i - step * W] : 0, y + step < H ? rows[i + step * W] : 0));
			}
		}
		return out;
	}

	/** Where all lines of sight meet, in blocks around the camera; view bobbing moves it. */
	static Vector4f eye(Matrix4f toWorld) {
		Vector4f eye = new Vector4f(0, 0, 1, 0).mul(toWorld);
		return eye.div(eye.w);
	}

	private static float length(float x, float y, float z) {
		return (float) Math.sqrt(x * x + y * y + z * z);
	}

	/**
	 * Looks at a box from here on.
	 *
	 * @return false when it reaches behind the camera, so nothing can be said about it
	 */
	boolean box(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
		float left = Float.MAX_VALUE, bottom = Float.MAX_VALUE, right = -Float.MAX_VALUE, top = -Float.MAX_VALUE;
		nearest = 0;
		for (int c = 0; c < 8; c++) {
			at.set((c & 1) == 0 ? minX : maxX, (c & 2) == 0 ? minY : maxY, (c & 4) == 0 ? minZ : maxZ, 1).mul(toScreen);
			if (at.w < CLOSE) return false;
			float x = at.x / at.w, y = at.y / at.w;
			left = Math.min(left, x);
			right = Math.max(right, x);
			bottom = Math.min(bottom, y);
			top = Math.max(top, y);
			nearest = Math.max(nearest, zeroToOne ? at.z / at.w : (at.z / at.w + 1) / 2);
		}
		inside = left >= -1 && right <= 1 && bottom >= -1 && top <= 1;
		x0 = Math.max(0, (int) Math.floor((left + 1) / 2 * W));
		x1 = Math.min(W - 1, (int) Math.floor((right + 1) / 2 * W));
		y0 = Math.max(0, (int) Math.floor((bottom + 1) / 2 * H));
		y1 = Math.min(H - 1, (int) Math.floor((top + 1) / 2 * H));
		return true;
	}

	/** The last box can't be seen in this very picture. Also true when it is beside the picture. */
	boolean hiddenNow() {
		return behind(far);
	}

	/** The last box can't be seen from anywhere on the way. */
	boolean hiddenAround() {
		return inside && behind(around);
	}

	private boolean behind(float[] cover) {
		for (int y = y0; y <= y1; y++) {
			for (int i = y * W + x0, end = y * W + x1; i <= end; i++) if (cover[i] <= nearest) return false;
		}
		return true;
	}
}
