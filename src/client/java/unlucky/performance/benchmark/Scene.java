package unlucky.performance.benchmark;

import java.util.List;

/**
 * One place in the benchmark's world. The block position never changes, so every player tests the same view.
 *
 * @param biome what grows there without mods that change world generation
 * @param crowd whether 200 mobs and 200 chests and pots stand around
 */
public record Scene(String name, int x, int y, int z, float pitch, String biome, boolean crowd) {
	static final long SEED = 8675309L;

	/** The two woods are close together and share most of their chunks. */
	private static final List<Scene> ALL = List.of(
			new Scene("Dark forest", 480, 71, -448, 0, "dark_forest", false),
			new Scene("Jungle", 416, 63, -576, 5, "jungle", false),
			new Scene("Mountains", 2720, 145, 1472, 20, "", false),
			new Scene("Plains", -128, 73, 128, 5, "plains", false),
			new Scene("Mobs and chests", -128, 78, 128, 25, "plains", true));

	public static List<Scene> all() {
		return ALL;
	}
}
