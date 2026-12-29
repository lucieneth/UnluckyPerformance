package unlucky.performance.render.cache;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.feature.FeatureRenderer;
import net.minecraft.client.renderer.feature.QuadParticleFeatureRenderer;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import unlucky.performance.feature.FrameSaver;
import unlucky.performance.render.parallel.ParallelFrame;

/**
 * Entities, block entities and particles that stay on the graphics card for several frames.
 *
 * <p>The game works out and uploads every vertex of them again for each frame. Those vertices are
 * relative to the camera's position but not to where it looks, so the same ones can be drawn again
 * from a camera that has turned or moved: the difference goes into the matrix. Terrain, the hand,
 * the block outline and the camera itself still follow every frame.
 *
 * <p>They live in a dispatcher and a vertex buffer of their own, because the game empties its
 * buffer after each use. Client thread only.
 */
public final class HeldWorld {
	/** Beyond this turn things would be missing at the edge of the picture, and names would lean. */
	private static final double MAX_TURN = Math.toRadians(1.5);
	private static final double MAX_MOVE_SQUARED = 1;

	private static FeatureRenderDispatcher dispatcher;
	private static StagedVertexBuffer buffer;
	private static final SubmitNodeStorage STORAGE = new SubmitNodeStorage();
	private static final Quaternionf ROTATION = new Quaternionf();
	private static FeatureRenderDispatcher.PreparedFrame held;
	/** The game's own frame, while the level is being drawn. */
	private static FeatureRenderDispatcher.PreparedFrame levelFrame;

	private static boolean building, reusing, preparing, expired;
	private static long builtAt, pausedUntil;
	private static int lastTick;
	private static ClientLevel level;
	private static Vec3 position = Vec3.ZERO, builtPosition = Vec3.ZERO;
	private static boolean outlines, transparency;
	/** For the tests; a longer age than the setting allows when not 0. */
	static long builds, reuses, testAge;

	private HeldWorld() {
	}

	/** Something the held vertices refer to is gone: the next frame builds them again. */
	public static void expire() {
		expired = true;
	}

	/** Something moves between the terrain and the held things and must not be missing in between. */
	public static void pause() {
		pausedUntil = System.nanoTime() + 500_000_000L;
	}

	/** At the start of a frame, before anything is looked up. */
	public static void decide(Camera camera) {
		Minecraft mc = Minecraft.getInstance();
		long now = System.nanoTime();
		// Decided but never drawn: what is held does not belong to the remembered camera.
		if (building) expired = true;
		building = reusing = false;
		if (!allowed(mc, camera, now)) {
			drop();
			return;
		}
		position = camera.position();
		boolean improved = mc.gameRenderer.useImprovedTransparency();
		boolean ticked = lastTick != mc.player.tickCount;
		lastTick = mc.player.tickCount;
		// A frame that already had to wait for a tick leaves the work to the next one.
		long age = testAge != 0 ? testAge : FrameSaver.holdNanos() * (ticked ? 2 : 1);
		reusing = held != null && !expired && now - builtAt < age && level == mc.level && transparency == improved
				&& position.distanceToSqr(builtPosition) < MAX_MOVE_SQUARED && turn(camera.rotation()) < MAX_TURN;
		if (reusing) return;
		building = true;
		expired = false;
		builtAt = now;
		level = mc.level;
		transparency = improved;
		builtPosition = position;
		ROTATION.set(camera.rotation());
	}

	private static boolean allowed(Minecraft mc, Camera camera, long now) {
		LocalPlayer player = mc.player;
		// What hangs on the player (body, vehicle, fishing line) has to move with the camera.
		return FrameSaver.holdsWorld() && player != null && mc.level != null && now >= pausedUntil
				&& !camera.isDetached() && camera.entity() == player && !player.isPassenger()
				&& player.fishing == null && !ParallelFrame.shadersActive();
	}

	private static double turn(Quaternionf now) {
		double dot = Math.abs(ROTATION.x * now.x + ROTATION.y * now.y + ROTATION.z * now.z + ROTATION.w * now.w);
		return 2 * Math.acos(Math.min(1, dot));
	}

	/** What is submitted now is drawn again after small turns and steps. */
	public static boolean building() {
		return building;
	}

	/** This frame draws the last one's things, nothing has to be looked up or submitted. */
	public static boolean reusing() {
		return reusing;
	}

	/** Before the first thing is submitted: the storage still belongs to the previous frame. */
	public static void beginSubmits() {
		if (!building) return;
		release();
		STORAGE.setUseImprovedTransparency(transparency);
	}

	/** Where entities, block entities and particles go. */
	public static SubmitNodeCollector collector(SubmitNodeCollector game) {
		return building ? STORAGE : game;
	}

	/** After the game has prepared its own frame, with the level's rotation in the model view matrix. */
	public static void prepare(FeatureRenderDispatcher game, FeatureRenderDispatcher.PreparedFrame frame, boolean showOutlines) {
		levelFrame = null;
		if (building) {
			outlines = showOutlines;
			if (!showOutlines) STORAGE.getSubmitsPerOrder().values().forEach(collection -> collection.outline.clear());
			if (dispatcher == null) create((DispatcherAccess) game);
			preparing = true;
			try {
				held = dispatcher.prepareFrame(STORAGE);
			} finally {
				preparing = false;
			}
			building = false;
			builds++;
		} else if (reusing && held != null) {
			refresh();
			reuses++;
		} else {
			return;
		}
		levelFrame = frame;
	}

	private static void create(DispatcherAccess game) {
		dispatcher = new FeatureRenderDispatcher(Minecraft.getInstance().gameRenderer.renderBuffers(),
				game.unlucky$modelManager(), game.unlucky$atlasManager(), game.unlucky$font(), game.unlucky$gameRenderState());
		buffer = new StagedVertexBuffer(() -> "Unlucky held entities", 1 << 20);
		((DispatcherAccess) dispatcher).unlucky$setBuffer(buffer);
	}

	/** Same vertices, this frame's camera, textures and texture animations. */
	private static void refresh() {
		var stack = RenderSystem.getModelViewStack();
		stack.pushMatrix();
		stack.translate((float) (builtPosition.x - position.x), (float) (builtPosition.y - position.y),
				(float) (builtPosition.z - position.z));
		try {
			for (FeatureRenderer<?> renderer : ((DispatcherAccess) dispatcher).unlucky$renderers().values()) {
				if (renderer instanceof Refreshable refreshable) {
					refreshable.unlucky$refresh(buffer);
				} else if (renderer instanceof QuadParticleFeatureRenderer) {
					renderer.finishPrepare(null);
				}
			}
		} finally {
			stack.popMatrix();
		}
	}

	/** The held frame to draw along with this one, or null. */
	public static FeatureRenderDispatcher.PreparedFrame with(FeatureRenderDispatcher.PreparedFrame frame) {
		return frame == levelFrame ? held : null;
	}

	public static boolean hasOutline() {
		return outlines && held.hasAnyOutline();
	}

	public static void endLevel() {
		levelFrame = null;
	}

	/** For a new draw group: the list that remembers its render types, null when it will not be held. */
	public static <T> List<T> memory() {
		return preparing ? new ArrayList<>() : null;
	}

	private static void release() {
		if (held == null) return;
		held.close();
		held = null;
		buffer.endFrame();
	}

	private static void drop() {
		release();
		level = null;
	}

	/** The game closes its renderer. */
	public static void close() {
		drop();
		if (dispatcher == null) return;
		dispatcher.close();
		buffer.close();
		dispatcher = null;
	}

	/** On a feature renderer whose draws can be repeated from another camera. */
	public interface Refreshable {
		void unlucky$refresh(StagedVertexBuffer buffer);
	}

	/** On {@code RenderTypeFeatureRenderer$Group}, which is private. */
	public interface HeldGroup {
		void unlucky$refresh(StagedVertexBuffer buffer);
	}
}
