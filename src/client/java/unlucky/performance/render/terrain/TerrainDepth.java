package unlucky.performance.render.terrain;

import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import java.nio.ByteOrder;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Consumer;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.resources.Identifier;

/**
 * Reads back how far away the solid terrain is, in small tiles. It is taken after the terrain and
 * before anything else, so mobs, water and items never count as cover. Render thread only.
 */
public final class TerrainDepth {
	/** Also in {@code depth_range.fsh}. */
	static final int WIDTH = 320, HEIGHT = 180;
	/** The graphics card is a few frames behind, so several may be on their way. */
	private static final int SLOTS = 3;

	private static final RenderPassLayout LAYOUT = RenderPassLayout.simple("Unlucky depth range", GpuFormat.RG32_FLOAT);
	private static final RenderPipeline PIPELINE = RenderPipeline.builder()
			.withLocation(Identifier.fromNamespaceAndPath("unlucky-performance", "pipeline/terrain_depth_range"))
			.withVertexShader("core/screentriangle")
			.withFragmentShader(Identifier.fromNamespaceAndPath("unlucky-performance", "terrain/depth_range"))
			.withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
			.withColorTargetState(new ColorTargetState(Optional.empty(), ColorTargetState.WRITE_ALL))
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
			.withCull(false)
			.build();

	private static final GpuBuffer[] BUFFERS = new GpuBuffer[SLOTS];
	private static final boolean[] BUSY = new boolean[SLOTS];
	private static TextureTarget tiles;
	private static Consumer<float[]> wanted;

	private TerrainDepth() {
	}

	/** Whether another one can be under way. */
	static boolean free() {
		return wanted == null && slot() >= 0;
	}

	/**
	 * Takes the depth of the frame that is about to be drawn.
	 *
	 * @param receiver gets farthest and nearest depth in turns, a few frames later
	 */
	static void request(Consumer<float[]> receiver) {
		wanted = receiver;
	}

	static void cancel() {
		wanted = null;
	}

	public static boolean due() {
		return wanted != null;
	}

	/**
	 * Has to interrupt the pass that draws the terrain, because its depth can't be read meanwhile.
	 *
	 * @return the pass to go on with
	 */
	public static RenderPass capture(RenderPass pass, RenderTarget main, GpuTextureView waterMask) {
		pass.close();
		Consumer<float[]> receiver = wanted;
		wanted = null;
		int slot = slot();
		if (slot >= 0) read(main, receiver, slot);
		RenderPass next = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Main after terrain",
				RenderPassLayouts.COLOR_DEPTH, main.getColorTextureView(), Optional.empty(), main.getDepthTextureView(), OptionalDouble.empty());
		RenderSystem.bindDefaultUniforms(next);
		next.setUniform("WaterMaskSampler", waterMask, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
		return next;
	}

	private static void read(RenderTarget main, Consumer<float[]> receiver, int slot) {
		if (tiles == null) tiles = new TextureTarget("Unlucky terrain depth", WIDTH, HEIGHT, GpuFormat.RG32_FLOAT, null);
		if (BUFFERS[slot] == null) {
			BUFFERS[slot] = RenderSystem.getDevice().createBuffer(() -> "Unlucky terrain depth",
					GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, WIDTH * HEIGHT * 8L);
		}
		GpuBuffer buffer = BUFFERS[slot];
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Unlucky terrain depth", LAYOUT, tiles.getColorTextureView())) {
			pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE, pass.activeSubpass()));
			pass.setUniform("InSampler", main.getDepthTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
			pass.draw(3, 1, 0, 0);
		}
		RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(tiles.getColorTexture(), buffer, 0L, 0);
		BUSY[slot] = true;
		RenderSystem.queueFencedTask(() -> {
			BUSY[slot] = false;
			float[] depth = new float[WIDTH * HEIGHT * 2];
			try (GpuBufferSlice.MappedView view = buffer.map(true, false)) {
				view.data().order(ByteOrder.nativeOrder()).asFloatBuffer().get(depth);
			}
			receiver.accept(depth);
		});
	}

	private static int slot() {
		for (int i = 0; i < SLOTS; i++) if (!BUSY[i]) return i;
		return -1;
	}
}
