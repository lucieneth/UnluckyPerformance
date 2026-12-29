package unlucky.performance.render.terrain;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Sodium's terrain pipelines a second time, with our own pixel shader ({@code shaders/terrain/fast.fsh}).
 * Everything else stays as Sodium builds it. Render thread only.
 */
public final class FastTerrainPixels {
	public static final Identifier SHADER = Identifier.fromNamespaceAndPath("unlucky-performance", "terrain/fast");
	private static final Map<Object, RenderPipeline> PIPELINES = new HashMap<>();
	private static boolean building;

	private FastTerrainPixels() {
	}

	/** @param build Sodium's own code, which asks {@link #building} which shader to use */
	public static RenderPipeline pipeline(Object parameters, Supplier<RenderPipeline> build) {
		RenderPipeline known = PIPELINES.get(parameters);
		if (known != null) return known;
		building = true;
		try {
			known = build.get();
		} finally {
			building = false;
		}
		PIPELINES.put(parameters, known);
		return known;
	}

	public static boolean building() {
		return building;
	}
}
