package unlucky.performance.render.parallel;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.particles.ParticleTypes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unlucky.performance.Features;
import unlucky.performance.feature.MultiThread;

/** A frame prepared on several threads has to be the same picture; how much time it saves is logged. */
public final class ParallelFrameCheck {
	private static final Logger LOGGER = LoggerFactory.getLogger("unlucky-performance-test");
	private static final String[] ITEMS = {"diamond_pickaxe", "grass_block", "oak_stairs", "apple", "glass", "stone_button"};
	private static final String[] MOBS = {"zombie", "cow", "sheep", "villager", "armor_stand", "spider", "creeper", "skeleton", "chicken", "enderman"};
	private static final String WORN = "{id:\"%s_%s\",count:1,components:{\"minecraft:enchantments\":{\"minecraft:unbreaking\":1}}}";
	private static final String[] BLOCKS = {"oak_stairs", "grass_block", "glass", "anvil", "slime_block"};

	private ParallelFrameCheck() {}

	public static void run(ClientGameTestContext context, TestSingleplayerContext singleplayer) {
		var module = Features.MULTI_THREAD;
		var server = singleplayer.getServer();
		double[] home = context.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getY(), mc.player.getZ(),
				mc.player.getYRot(), mc.player.getXRot()});
		int x = (int) Math.floor(home[0]), z = (int) Math.floor(home[2]), y = 180;
		boolean wasOn = module.isEnabled();
		boolean mobs = module.mobs.get(), models = module.models.get(), particles = module.particles.get();
		int threads = module.threads.get();
		double glint = context.computeOnClient(mc -> mc.options.glintSpeed().get());
		boolean vignette = context.computeOnClient(mc -> mc.options.vignette().get());
		try {
			context.runOnClient(mc -> {
				// It creeps towards the light level for hundreds of ticks, longer than the scene waits.
				mc.options.vignette().set(false);
				mc.options.glintSpeed().set(0.0);
				mc.gui.setScreen(null);
				mc.gui.toastManager().clear();
			});
			server.runCommand("fill %d %d %d %d %d %d stone".formatted(x - 2, y - 1, z - 2, x + 2, y - 1, z + 2));
			server.runCommand("fill %d %d %d %d %d %d white_concrete".formatted(x - 12, y - 5, z + 12, x + 12, y + 9, z + 12));
			server.runCommand("tp @p %d.5 %d %d.5 0 0".formatted(x, y, z));
			// Long enough for the fog to settle after the climb.
			context.waitTicks(100);
			server.runOnServer(s -> {
				var source = s.createCommandSourceStack().withSuppressedOutput();
				int n = 0;
				for (int dx = -12; dx <= 12; dx++) {
					for (int dy = -5; dy <= 9; dy++, n++) {
						s.getCommands().performPrefixedCommand(source, "summon item_frame %d %d %d {Facing:2b,Tags:[\"mt\"],Item:{id:\"%s\",count:1}}"
								.formatted(x + dx, y + dy, z + 11, ITEMS[n % ITEMS.length]));
						if ((dx + dy & 1) == 0) s.getCommands().performPrefixedCommand(source,
								"summon block_display %d %d %d {Tags:[\"mt\"],block_state:{Name:\"%s\"},transformation:{left_rotation:[0f,0.38f,0f,0.92f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[0.4f,0.4f,0.4f]}}"
										.formatted(x + dx, y + dy, z + 9, BLOCKS[n % BLOCKS.length]));
					}
				}
				for (int i = 0; i < 80; i++) {
					String kind = i % 3 == 0 ? "diamond" : i % 3 == 1 ? "iron" : "golden";
					s.getCommands().performPrefixedCommand(source, ("summon %s %d %d %d {Tags:[\"mt\"],NoAI:1b,NoGravity:1b,Silent:1b,Rotation:[%df,%df],"
							+ "equipment:{head:%s,chest:%s,legs:%s,feet:%s}}").formatted(MOBS[i % MOBS.length], x - 10 + i % 20, y - 4 + i / 20 * 3,
							z + 6 + i % 3, i * 37 % 360, i * 13 % 60 - 30, WORN.formatted(kind, "helmet"), WORN.formatted(kind, "chestplate"),
							WORN.formatted(kind, "leggings"), WORN.formatted(kind, "boots")));
				}
			});
			context.waitTicks(20);
			context.runOnClient(mc -> {
				var random = new java.util.Random(1);
				// Over one half of the wall only, so the other half shows the models.
				for (int i = 0; i < 3000; i++) {
					var type = switch (i % 4) {
						case 0 -> ParticleTypes.CAMPFIRE_COSY_SMOKE;
						case 1 -> ParticleTypes.CLOUD;
						case 2 -> ParticleTypes.FLAME;
						default -> ParticleTypes.END_ROD;
					};
					mc.particleEngine.createParticle(type, x + random.nextDouble() * 9, y - 3 + random.nextDouble() * 9,
							z + 4 + random.nextDouble() * 5, 0, 0, 0);
				}
			});
			context.waitTicks(3);
			server.runCommand("tick freeze");
			context.waitTicks(5);

			Path before = shot(context, module, "multithread_off", 0);
			ParallelFrame.modelRuns = ParallelFrame.extractRuns = ParallelFrame.particleRuns = 0;
			ModelCubes.runs = ModelCubes.cubes = ModelCubes.refused = 0;
			Path[] split = new Path[] {shot(context, module, "multithread_1", 1), shot(context, module, "multithread_3", 3),
					shot(context, module, "multithread_7", 7)};
			LOGGER.info("[multithread] split loops: {} models, {} particle states, {} particle layers",
					ParallelFrame.modelRuns, ParallelFrame.extractRuns, ParallelFrame.particleRuns);
			require(!ParallelFrame.hasFailed(), "No worker failed");
			LOGGER.info("[multithread] mobs: {} groups split, {} cubes later, {} cubes at once", ModelCubes.runs, ModelCubes.cubes, ModelCubes.refused);
			require(ModelCubes.runs > 0, "Mob models were split");
			require(ModelCubes.refused < ModelCubes.cubes / 10, "Nearly every cube could be put off");
			require(ParallelFrame.modelRuns > 0, "Item and block models were split");
			require(ParallelFrame.extractRuns > 0, "Particle states were split");
			require(ParallelFrame.particleRuns > 0, "Particle vertices were split");
			Path after = shot(context, module, "multithread_off_again", 0);
			for (Path path : split) compare(before, path, after);
			brokenWorker(context, module);
			require(!ParallelFrame.hasFailed(), "No worker failed in the long run");
		} finally {
			context.runOnClient(mc -> {
				module.setEnabled(wasOn);
				module.models.set(models);
				module.mobs.set(mobs);
				module.particles.set(particles);
				module.threads.set(threads);
				mc.options.vignette().set(vignette);
				mc.options.glintSpeed().set(glint);
				mc.particleEngine.clearParticles();
			});
			server.runCommand("tick unfreeze");
			server.runCommand("kill @e[tag=mt]");
			server.runCommand("fill %d %d %d %d %d %d air".formatted(x - 12, y - 5, z - 2, x + 12, y + 9, z + 12));
			server.runCommand(String.format(java.util.Locale.ROOT, "tp @p %f %f %f %f %f",
					home[0], home[1], home[2], home[3], home[4]));
			context.waitTicks(10);
		}
	}

	/** The very frame in which a worker fails has to be whole, and the next ones go without workers. */
	private static void brokenWorker(ClientGameTestContext context, MultiThread module) {
		context.runOnClient(mc -> {
			mode(module, 0, true, true, true);
			Path before = frame(mc, "multithread_unbroken");
			mode(module, 3, true, false, false);
			for (int i = 0; i < 3; i++) mc.renderFrame(true);
			require(!ParallelFrame.hasFailed(), "Nothing has failed yet");
			Path broken;
			ModelCubes.breakSlice = true;
			try {
				broken = frame(mc, "multithread_broken");
			} finally {
				ModelCubes.breakSlice = false;
			}
			require(ParallelFrame.hasFailed(), "The broken worker was noticed");
			int runs = ModelCubes.runs, cubes = ModelCubes.cubes;
			mc.renderFrame(true);
			require(ModelCubes.runs == runs && ModelCubes.cubes == cubes, "Workers stay off after a failure");
			ParallelFrame.forgetFailure();
			mode(module, 0, true, true, true);
			compare(before, broken, frame(mc, "multithread_unbroken_again"));
		});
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

	private static Path shot(ClientGameTestContext context, MultiThread module, String name, int threads) {
		context.runOnClient(mc -> mode(module, threads, true, true, true));
		return context.takeScreenshot(name);
	}

	private static void mode(MultiThread module, int threads, boolean mobs, boolean models, boolean particles) {
		module.setEnabled(threads > 0);
		if (threads > 0) module.threads.set(threads);
		module.mobs.set(mobs);
		module.models.set(models);
		module.particles.set(particles);
	}

	/** Pixels that differ between the two ordinary pictures (clouds) say nothing and are left out. */
	private static void compare(Path beforePath, Path splitPath, Path afterPath) {
		try (NativeImage before = NativeImage.read(Files.readAllBytes(beforePath));
				NativeImage split = NativeImage.read(Files.readAllBytes(splitPath));
				NativeImage after = NativeImage.read(Files.readAllBytes(afterPath))) {
			int moved = 0, wrong = 0, total = before.getWidth() * before.getHeight();
			for (int py = 0; py < before.getHeight(); py++) {
				for (int px = 0; px < before.getWidth(); px++) {
					if (before.getPixel(px, py) != after.getPixel(px, py)) moved++;
					else if (before.getPixel(px, py) != split.getPixel(px, py)) wrong++;
				}
			}
			LOGGER.info("[multithread] {}: {} of {} pixels moving, {} wrong", splitPath.getFileName(), moved, total, wrong);
			require(moved < total / 10, "The scene stands still: " + moved);
			require(wrong == 0, wrong + " pixels differ from the ordinary frame in " + splitPath.getFileName());
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) throw new AssertionError("MultiThread: " + message);
	}
}
