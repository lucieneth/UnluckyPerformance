package unlucky.performance;

import java.util.List;
import unlucky.performance.feature.AutoDrawDistance;
import unlucky.performance.feature.FastTerrain;
import unlucky.performance.feature.FocusFps;
import unlucky.performance.feature.FrameSaver;
import unlucky.performance.feature.GeometryCache;
import unlucky.performance.feature.ItemFrames;
import unlucky.performance.feature.MultiThread;
import unlucky.performance.feature.WholeFrames;
import unlucky.performance.settings.Feature;

/** Everything the mod can do, in the order the settings show it. */
public final class Features {
	public static final FastTerrain FAST_TERRAIN = new FastTerrain();
	public static final FrameSaver FRAME_SAVER = new FrameSaver();
	public static final WholeFrames WHOLE_FRAMES = new WholeFrames();
	public static final GeometryCache GEOMETRY_CACHE = new GeometryCache();
	public static final MultiThread MULTI_THREAD = new MultiThread();
	public static final ItemFrames ITEM_FRAMES = new ItemFrames();
	public static final AutoDrawDistance AUTO_DRAW_DISTANCE = new AutoDrawDistance();
	public static final FocusFps FOCUS_FPS = new FocusFps();

	public static final List<Feature> ALL = List.of(FAST_TERRAIN, FRAME_SAVER, WHOLE_FRAMES, GEOMETRY_CACHE,
			MULTI_THREAD, ITEM_FRAMES, AUTO_DRAW_DISTANCE, FOCUS_FPS);

	private Features() {
	}

	/** Everything that is switched on gets its tick. */
	static void tick() {
		for (Feature feature : ALL) {
			if (feature.isEnabled()) feature.onTick();
		}
	}
}
