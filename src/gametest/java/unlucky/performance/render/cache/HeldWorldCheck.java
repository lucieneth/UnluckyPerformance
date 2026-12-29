package unlucky.performance.render.cache;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unlucky.performance.feature.FrameSaver;

/** Entities drawn again from another camera have to be where the game would put them. */
final class HeldWorldCheck {
	private static final Logger LOGGER = LoggerFactory.getLogger("unlucky-performance-test");

	private HeldWorldCheck() {
	}

	static void run(ClientGameTestContext context, FrameSaver module, int x, int y, int z) {
		boolean improved = context.computeOnClient(mc -> mc.options.improvedTransparency().get());
		try {
			for (boolean fancy : new boolean[] {false, true}) {
				context.runOnClient(mc -> mc.options.improvedTransparency().set(fancy));
				context.waitTicks(10);
				String name = fancy ? "held_fancy" : "held_plain";
				context.runOnClient(mc -> {
					module.setEnabled(true);
					for (int turn = 0; turn < 3; turn++) {
						check(mc, module, name + "_" + turn + "_still", x + .5, y, z + .5, turn * 120 - 45, 0, 0, 0.0005);
						check(mc, module, name + "_" + turn + "_moved", x + .5, y, z + .5, turn * 120 - 45, 0.4, 1, 0.02);
					}
				});
			}
			context.runOnClient(mc -> rules(mc, module, x, y, z));
		} finally {
			context.runOnClient(mc -> {
				HeldWorld.testAge = 0;
				module.world.set(true);
				mc.options.improvedTransparency().set(improved);
			});
			context.waitTicks(2);
		}
	}

	/** Builds from a camera that is off by {@code move} blocks and {@code turn} degrees, then draws from the right one. */
	private static void check(Minecraft mc, FrameSaver module, String name, double x, double y, double z, float yaw,
			double move, float turn, double allowed) {
		mc.gui.toastManager().clear();
		module.world.set(false);
		place(mc, x, y, z, yaw, 5);
		mc.renderFrame(true);
		Path before = frame(mc, name + "_before");
		module.world.set(true);
		HeldWorld.testAge = 60_000_000_000L;
		HeldWorld.expire();
		place(mc, x - move, y, z + move, yaw - turn, 5);
		long builds = HeldWorld.builds, reuses = HeldWorld.reuses;
		mc.renderFrame(true);
		require(HeldWorld.builds == builds + 1, name + ": the first frame builds");
		place(mc, x, y, z, yaw, 5);
		Path held = frame(mc, name);
		require(HeldWorld.builds == builds + 1 && HeldWorld.reuses > reuses, name + ": the picture shows held entities");
		HeldWorld.testAge = 0;
		module.world.set(false);
		Path after = frame(mc, name + "_after");
		double share = different(before, held, after);
		LOGGER.info("[framesaver] {}: {} % of the pixels differ", name, String.format(java.util.Locale.ROOT, "%.4f", share * 100));
		require(share <= allowed, name + ": " + share * 100 + " % of the pixels differ");
	}

	/** When held entities must not be used. */
	private static void rules(Minecraft mc, FrameSaver module, int x, int y, int z) {
		module.world.set(true);
		HeldWorld.testAge = 60_000_000_000L;
		place(mc, x + .5, y, z + .5, 0, 5);
		mc.renderFrame(true);
		require(!builds(mc), "A still camera reuses");
		place(mc, x + .5, y, z + .5, 5, 5);
		require(builds(mc), "A quick turn builds");
		place(mc, x + 3.5, y, z + .5, 5, 5);
		require(builds(mc), "A jump builds");
		HeldWorld.expire();
		require(builds(mc), "An expired frame builds");
		HeldWorld.testAge = 1;
		require(builds(mc), "An old frame builds");
		HeldWorld.testAge = 60_000_000_000L;
		mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
		long builds = HeldWorld.builds, reuses = HeldWorld.reuses;
		mc.renderFrame(true);
		mc.renderFrame(true);
		mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
		require(builds == HeldWorld.builds && reuses == HeldWorld.reuses, "Third person is left to the game");
		HeldWorld.testAge = 0;
	}

	private static boolean builds(Minecraft mc) {
		long builds = HeldWorld.builds;
		mc.renderFrame(true);
		return HeldWorld.builds > builds;
	}

	private static void place(Minecraft mc, double x, double y, double z, float yaw, float pitch) {
		mc.player.setPos(x, y, z);
		mc.player.setOldPosAndRot();
		mc.player.setYRot(yaw);
		mc.player.yRotO = yaw;
		mc.player.setXRot(pitch);
		mc.player.xRotO = pitch;
	}

	/** Exactly the next frame, unlike the test framework's screenshots. */
	private static Path frame(Minecraft mc, String name) {
		mc.renderFrame(true);
		NativeImage[] picture = new NativeImage[1];
		Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> picture[0] = image);
		for (int i = 0; i < 200 && picture[0] == null; i++) mc.renderFrame(true);
		require(picture[0] != null, "The picture arrived");
		Path file = mc.gameDirectory.toPath().resolve("screenshots").resolve(name + ".png");
		try (NativeImage image = picture[0]) {
			Files.createDirectories(file.getParent());
			image.writeToFile(file);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
		return file;
	}

	/** Pixels that also changed between the two ordinary pictures say nothing. */
	private static double different(Path beforePath, Path heldPath, Path afterPath) {
		try (NativeImage before = NativeImage.read(Files.readAllBytes(beforePath));
				NativeImage held = NativeImage.read(Files.readAllBytes(heldPath));
				NativeImage after = NativeImage.read(Files.readAllBytes(afterPath))) {
			int wrong = 0;
			for (int y = 0; y < held.getHeight(); y++) {
				for (int x = 0; x < held.getWidth(); x++) {
					int a = before.getPixel(x, y), b = held.getPixel(x, y), c = after.getPixel(x, y);
					if (far(a, b) && far(c, b) && !far(a, c)) wrong++;
				}
			}
			return wrong / (double) (held.getWidth() * held.getHeight());
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private static boolean far(int a, int b) {
		for (int shift = 0; shift < 24; shift += 8) {
			if (Math.abs((a >> shift & 255) - (b >> shift & 255)) > 12) return true;
		}
		return false;
	}

	private static void require(boolean condition, String message) {
		if (!condition) throw new AssertionError(message);
	}
}
