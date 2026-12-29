package unlucky.performance.render.terrain;

import java.util.function.Supplier;

/**
 * Where in a section its blocks really are. A section is cut into 4 x 4 x 4 cells of 4 blocks, and for
 * each direction that faces can have, 64 bits tell which cells hold some of them. That is noted while
 * Sodium builds the section.
 *
 * <p>The array has {@link #DIRECTIONS} words in Sodium's order, one for see-through blocks, and how far
 * models stick out of the section, as the bits of a float.
 */
public final class SectionCells {
	/** Six sides, and everything slanted. */
	public static final int DIRECTIONS = 7;
	public static final int SEE_THROUGH = 7, STICKS_OUT = 8, SIZE = 9;
	/** One bit for each word above {@link #STICKS_OUT}. */
	public static final byte ALL = -1;

	/** What isn't known may be anywhere, as may the parts of models that stick out. */
	private static final long[] UNKNOWN = {-1, -1, -1, -1, -1, -1, -1, -1, Float.floatToRawIntBits(0.5f)};
	/** Against rounding. */
	private static final float MARGIN = 0.02f;

	private SectionCells() {
	}

	public interface Holder {
		/** Null when nobody took notes. */
		long[] unlucky$cells();

		void unlucky$cells(long[] cells);
	}

	/** All sections of one region by index. */
	public interface Region {
		long[][] unlucky$sectionCells();
	}

	/** A section in the making. */
	public interface Source {
		void unlucky$notes(Supplier<long[]> cells);
	}

	/** One buffer that quads go to. */
	public interface Notes {
		void unlucky$facing(int direction);

		long unlucky$filled();

		float unlucky$sticksOut();
	}

	/** The cells between two corners. Something flat between two cells counts to the block it belongs to. */
	public static long cells(float minX, float minY, float minZ, float maxX, float maxY, float maxZ, int direction) {
		// Sodium's order: +x, +y, +z, -x, -y, -z, slanted
		int x = range(minX, maxX, direction == 3), y = range(minY, maxY, direction == 4), z = range(minZ, maxZ, direction == 5);
		long cells = 0;
		for (int k = z & 15; k <= z >> 4; k++) {
			for (int j = y & 15; j <= y >> 4; j++) {
				for (int i = x & 15; i <= x >> 4; i++) cells |= 1L << (i | j << 2 | k << 4);
			}
		}
		return cells;
	}

	private static int range(float min, float max, boolean backwards) {
		int from = (int) Math.floor(min / 4), to = (int) Math.ceil(max / 4) - 1;
		if (to < from) {
			if (backwards) to = from;
			else from = to;
		}
		return Math.clamp(from, 0, 3) | Math.clamp(to, 0, 3) << 4;
	}

	/**
	 * Which directions of a section needn't be drawn, one bit each.
	 *
	 * @param x,y,z the corner of the section, from the camera
	 * @param eye six numbers: the smallest and largest x, y and z the eye may have, from the camera
	 * @param out gets the answer for this very picture, and for everywhere on the way
	 */
	static void judge(Cover cover, long[] cells, float x, float y, float z, float[] eye, byte[] out) {
		if (cells == null) cells = UNKNOWN;
		float over = Float.intBitsToFloat((int) cells[STICKS_OUT]) + MARGIN;
		long any = 0;
		for (int d = 0; d <= SEE_THROUGH; d++) any |= cells[d];
		int minX = 4, minY = 4, minZ = 4, maxX = -1, maxY = -1, maxZ = -1;
		for (long left = any; left != 0; left &= left - 1) {
			int cell = Long.numberOfTrailingZeros(left);
			minX = Math.min(minX, cell & 3);
			maxX = Math.max(maxX, cell & 3);
			minY = Math.min(minY, cell >> 2 & 3);
			maxY = Math.max(maxY, cell >> 2 & 3);
			minZ = Math.min(minZ, cell >> 4);
			maxZ = Math.max(maxZ, cell >> 4);
		}
		boolean now = false, around = false;
		if (any == 0 || box(cover, x, y, z, minX, minY, minZ, maxX, maxY, maxZ, over)) {
			now = any == 0 || cover.hiddenNow();
			around = any == 0 || now && cover.hiddenAround();
		}
		out[0] = out[1] = ALL;
		if (around) return;

		long seen = 0, seenAround = 0;
		for (long left = any; left != 0; left &= left - 1) {
			int cell = Long.numberOfTrailingZeros(left);
			int i = cell & 3, j = cell >> 2 & 3, k = cell >> 4;
			boolean known = box(cover, x, y, z, i, j, k, i, j, k, over);
			boolean hidden = known && (now || cover.hiddenNow());
			long bit = left & -left;
			if (!hidden) seen |= bit;
			if (!hidden || !cover.hiddenAround()) seenAround |= bit;
		}
		out[0] = out[1] = 0;
		for (int d = 0; d <= SEE_THROUGH; d++) {
			long front = cells[d] & front(d, x, y, z, eye, over);
			if ((front & seen) == 0) out[0] |= (byte) (1 << d);
			if ((front & seenAround) == 0) out[1] |= (byte) (1 << d);
		}
		if (now) out[0] = ALL;
	}

	/** The cells whose faces of this direction may be turned to the eye. */
	private static long front(int direction, float x, float y, float z, float[] eye, float over) {
		if (direction >= 6) return -1;
		int axis = direction % 3;
		float corner = axis == 0 ? x : axis == 1 ? y : z;
		long cells = 0;
		for (int i = 0; i < 4; i++) {
			boolean front = direction < 3 ? eye[2 * axis + 1] > corner + 4 * i - over : eye[2 * axis] < corner + 4 * i + 4 + over;
			if (front) cells |= SLICES[axis][i];
		}
		return cells;
	}

	/** All cells with the same place on one axis. */
	private static final long[][] SLICES = new long[3][4];

	static {
		for (int cell = 0; cell < 64; cell++) for (int axis = 0; axis < 3; axis++) SLICES[axis][cell >> 2 * axis & 3] |= 1L << cell;
	}

	/** Models may stick out of the section, but not of the cells inside it. */
	private static boolean box(Cover cover, float x, float y, float z, int minX, int minY, int minZ, int maxX, int maxY, int maxZ, float over) {
		return cover.box(x + 4 * minX - (minX == 0 ? over : MARGIN), y + 4 * minY - (minY == 0 ? over : MARGIN), z + 4 * minZ - (minZ == 0 ? over : MARGIN),
				x + 4 * maxX + 4 + (maxX == 3 ? over : MARGIN), y + 4 * maxY + 4 + (maxY == 3 ? over : MARGIN), z + 4 * maxZ + 4 + (maxZ == 3 ? over : MARGIN));
	}
}
