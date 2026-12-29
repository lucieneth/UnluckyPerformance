package unlucky.performance.hud;

import unlucky.performance.Features;
import unlucky.performance.UnluckyPerformance;
import java.util.List;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.pip.GuiBannerResultRenderer;
import net.minecraft.client.gui.render.pip.GuiBookModelRenderer;
import net.minecraft.client.gui.render.pip.GuiEntityRenderer;
import net.minecraft.client.gui.render.pip.GuiProfilerChartRenderer;
import net.minecraft.client.gui.render.pip.GuiSkinRenderer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.slf4j.Logger;

/**
 * Keeps the drawn HUD in a texture and redraws it at a fixed rate instead of every frame.
 *
 * <p>The HUD is recorded into its own
 * {@link GuiRenderState} and drawn by its own {@link GuiRenderer} into a transparent window-sized
 * target; every frame then adds the used parts of it to the game's GUI, see {@link HudPicture}. Vanilla's translucent blend
 * accumulates alpha, so the target holds premultiplied color and the picture reproduces the direct drawing.
 *
 * <p>Extraction ({@link #begin}) and drawing ({@link #drawPending}) are separate because
 * the game separates them: the texture has to be filled before the main GUI samples it.
 */
public final class HudCache {
	private static final Logger LOGGER = UnluckyPerformance.LOGGER;
	private static final Vector4fc TRANSPARENT = new Vector4f(0.0f);

	/** Where the HUD's own renderer draws while it runs; null leaves the game's renderer alone. */
	private static RenderTarget redirect;

	/** Tests run far below the refresh rate, where the cache would stand down. */
	static boolean ignoreFrameRate;

	/** Whether one of the pictures is already being redrawn this frame. */
	private static boolean redrawing;

	private final String name;
	private final GuiRenderState state = new GuiRenderState();
	private GuiRenderer renderer;
	private TextureTarget target;
	private final HudPicture picture = new HudPicture();
	private int guiScale;
	private int guiWidth;
	private int guiHeight;
	private boolean pending;
	private boolean active;
	private boolean broken;
	private long lastFrame;
	private long nextRefresh;
	private double frameNanos;

	public HudCache(String name) {
		this.name = name;
	}

	/** The HUD's texture while its renderer draws, otherwise the target vanilla asked for. */
	public static RenderTarget redirect(RenderTarget original) {
		return redirect != null ? redirect : original;
	}

	/** How many pixels of the screen the stored picture covers. */
	int pixels() {
		return picture.pixels(guiScale);
	}

	/** Whether the last frame came from the texture. */
	boolean active() {
		return active;
	}

	/**
	 * Decides where this frame's HUD goes and adds the stored picture to {@code g} if it is used.
	 *
	 * @return where to draw the HUD, or null when the stored picture is still good
	 */
	public GuiGraphicsExtractor begin(GuiGraphicsExtractor g, boolean allowed) {
		long now = System.nanoTime();
		long period = (long) (1.0e9 / Features.FRAME_SAVER.hudRate.get());
		// Asked every frame, so that the frame rate is known by the time it matters.
		boolean worthIt = worthIt(now, period);
		Minecraft mc = Minecraft.getInstance();
		int width = mc.getWindow().getWidth();
		int height = mc.getWindow().getHeight();
		int scale = mc.getWindow().getGuiScale();
		if (broken || !allowed || !worthIt || width <= 0 || height <= 0) {
			active = false;
			pending = false;
			return g;
		}
		boolean stale = !active || scale != guiScale;
		if (target == null) {
			target = new TextureTarget(name, width, height, GpuFormat.RGBA8_UNORM, null);
			stale = true;
		} else if (target.width != width || target.height != height) {
			target.resize(width, height);
			stale = true;
		}
		active = true;
		// The GUI size is rounded up to whole units, so the last one can reach past the
		// texture. Scaling the UVs by the same amount keeps texels on pixels.
		g.guiRenderState.addGuiElement(new HudPicture.Element(picture,
				TextureSetup.singleTexture(target.getColorTextureView(),
						RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST)),
				(float) scale / width, (float) scale / height, new ScreenRectangle(0, 0, g.guiWidth(), g.guiHeight())));
		// Two pictures redrawn in one frame would make that frame twice as slow; one can wait.
		if (!stale && !pending && (now < nextRefresh || redrawing)) return null;
		state.reset();
		pending = true;
		redrawing = true;
		guiScale = scale;
		guiWidth = g.guiWidth();
		guiHeight = g.guiHeight();
		// Keep the cadence, but never try to catch up after a hitch.
		nextRefresh = stale || now - nextRefresh > period ? now + period : nextRefresh + period;
		return new GuiGraphicsExtractor(mc, state, -1, -1);
	}

	/** Fills the texture when this frame recorded a new HUD. Runs right before the game draws its GUI. */
	public void drawPending() {
		redrawing = false;
		if (!pending || target == null) return;
		pending = false;
		try {
			if (renderer == null) renderer = createRenderer();
			RenderSystem.getDevice().createCommandEncoder().clearColorTexture(target.getColorTexture(), TRANSPARENT);
			picture.cover(state, guiWidth, guiHeight);
			redirect = target;
			renderer.render();
			renderer.endFrame();
		} catch (RuntimeException e) {
			LOGGER.error("HUD cache failed, drawing the HUD directly from now on", e);
			broken = true;
		} finally {
			redirect = null;
		}
	}

	public void close() {
		if (renderer != null) renderer.close();
		if (target != null) target.destroyBuffers();
		renderer = null;
		target = null;
		active = false;
		pending = false;
	}

	/**
	 * Below roughly the refresh rate nearly every frame would redraw the texture and then
	 * draw it too. The two thresholds keep a frame rate near the limit from flipping.
	 */
	private boolean worthIt(long now, long period) {
		double elapsed = Math.min(now - lastFrame, 100_000_000L);
		lastFrame = now;
		frameNanos += (elapsed - frameNanos) * 0.1;
		return ignoreFrameRate || frameNanos < period * (active ? 0.85 : 0.7);
	}

	private GuiRenderer createRenderer() {
		Minecraft mc = Minecraft.getInstance();
		return new GuiRenderer(state, mc.gameRenderer.featureRenderDispatcher(), List.of(
				new GuiEntityRenderer(mc.getEntityRenderDispatcher()),
				new GuiSkinRenderer(),
				new GuiBookModelRenderer(),
				new GuiBannerResultRenderer(mc.getAtlasManager()),
				new GuiProfilerChartRenderer()));
	}
}
