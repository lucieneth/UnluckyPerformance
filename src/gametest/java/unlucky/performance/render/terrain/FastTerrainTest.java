package unlucky.performance.render.terrain;

import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Objects;
import java.util.Random;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unlucky.performance.Features;
import unlucky.performance.feature.FastTerrain;

/** Blocks behind a wall are left out, and are there in the very frame the wall opens. */
public final class FastTerrainTest {
	private static final Logger LOGGER = LoggerFactory.getLogger("unlucky-performance-test");
	private static final String[] COLORS = {"red_wool", "lime_wool", "blue_wool", "yellow_wool", "sea_lantern", "diamond_ore"};
	private static final String[] CHESTS = {"chest", "ender_chest", "red_shulker_box", "decorated_pot", "bell"};
	/** The game itself lights and fades a little between two pictures. */
	private static final int FEW = 20;

	public static void run(ClientGameTestContext context, TestServerContext server) {
		// It only changes what Sodium draws.
		if (!FabricLoader.getInstance().isModLoaded("sodium")) return;
		FastTerrain module = Features.FAST_TERRAIN;
		boolean wasOn = module.isEnabled(), pixels = module.pixels.get(), culling = module.culling.get(), things = module.things.get();
		double[] home = context.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getY(), mc.player.getZ(),
				mc.player.getYRot(), mc.player.getXRot()});
		int x = (int) Math.floor(home[0]), z = (int) Math.floor(home[2]), y = 180;
		try {
			context.runOnClient(mc -> mc.gui.setScreen(null));
			server.runCommand("fill %d %d %d %d %d %d stone".formatted(x - 3, y - 1, z - 3, x + 3, y - 1, z + 3));
			server.runCommand("fill %d %d %d %d %d %d stone".formatted(x - 40, y - 30, z + 8, x + 40, y + 30, z + 8));
			server.runOnServer(s -> {
				var source = s.createCommandSourceStack().withSuppressedOutput();
				Random random = new Random(7);
				for (int i = 0; i < 600; i++) {
					s.getCommands().performPrefixedCommand(source, "setblock %d %d %d %s".formatted(x - 24 + random.nextInt(48),
							y - 16 + random.nextInt(32), z + 24 + random.nextInt(24), COLORS[i % COLORS.length]));
				}
				for (int i = 0; i < 60; i++) {
					s.getCommands().performPrefixedCommand(source, "setblock %d %d %d %s".formatted(x - 12 + random.nextInt(24),
							y - 6 + random.nextInt(14), z + 20 + random.nextInt(4), CHESTS[i % CHESTS.length]));
					s.getCommands().performPrefixedCommand(source, "summon %s %d.5 %d %d.5 {NoAI:1b,NoGravity:1b,Silent:1b,Tags:[hidden]%s}".formatted(
							i % 2 == 0 ? "pig" : "armor_stand", x - 12 + random.nextInt(24), y - 6 + random.nextInt(14), z + 16 + random.nextInt(4),
							i == 0 ? ",Glowing:1b" : i == 1 ? ",CustomName:\"Named\",CustomNameVisible:1b" : ""));
				}
			});
			server.runCommand("tp @p %d.5 %d %d.5 0 0".formatted(x, y, z));
			context.waitTicks(60);
			context.runOnClient(mc -> {
				if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle();
				module.pixels.set(false);
				module.culling.set(true);
				module.things.set(true);
				module.setEnabled(true);
				settle(mc);
				check(HiddenTerrain.skipped > 0, "nothing behind the wall was left out");
				brokenFrame(mc);
				things(mc);
				settle(mc);
				LOGGER.info("[terrain] behind the wall: {} of {} sections left out", HiddenTerrain.skipped, HiddenTerrain.inView);
				for (int i = 0; i < 4; i++) {
					BlockPos middle = new BlockPos(x - 9 + 6 * i, y + 1 + i % 2, z + 8);
					opens(mc, middle, i % 2 == 0 ? 1 : 2);
				}
			});
			context.runOnClient(mc -> {
				module.setEnabled(false);
				mc.renderFrame(true);
				check(!FastTerrain.culling(), "still on");
			});
		} finally {
			context.runOnClient(mc -> {
				if (mc.gui.hud.isHidden()) mc.gui.hud.toggle();
				HiddenTerrain.showAll = false;
				module.things.set(things);
				module.setEnabled(wasOn);
				module.pixels.set(pixels);
				module.culling.set(culling);
			});
			server.runCommand("kill @e[tag=hidden]");
			server.runCommand("fill %d %d %d %d %d %d air".formatted(x - 12, y - 6, z + 20, x + 12, y + 8, z + 23));
			server.runCommand("fill %d %d %d %d %d %d air".formatted(x - 40, y - 30, z + 8, x + 40, y + 30, z + 8));
			// Two halves: one fill may only change 32,768 blocks.
			server.runCommand("fill %d %d %d %d %d %d air".formatted(x - 24, y - 16, z + 24, x + 24, y, z + 47));
			server.runCommand("fill %d %d %d %d %d %d air".formatted(x - 24, y + 1, z + 24, x + 24, y + 16, z + 47));
			server.runCommand("fill %d %d %d %d %d %d air".formatted(x - 3, y - 1, z - 3, x + 3, y - 1, z + 3));
			server.runCommand(String.format(Locale.ROOT, "tp @p %f %f %f %f %f", home[0], home[1], home[2], home[3], home[4]));
			context.waitTicks(20);
		}
	}

	/** The first frame after the game starts comes before the camera's first tick, with a field of view of 0. */
	private static void brokenFrame(Minecraft mc) {
		String[] names = {"fovModifier", "oldFovModifier"};
		Object camera = mc.gameRenderer.mainCamera();
		try {
			float[] were = new float[names.length];
			for (int i = 0; i < names.length; i++) {
				var field = Camera.class.getDeclaredField(names[i]);
				field.setAccessible(true);
				were[i] = field.getFloat(camera);
				field.setFloat(camera, 0);
			}
			mc.renderFrame(true);
			for (int i = 0; i < names.length; i++) {
				var field = Camera.class.getDeclaredField(names[i]);
				field.setAccessible(true);
				field.setFloat(camera, were[i]);
			}
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
		settle(mc);
		int worst = 0;
		for (int i = 0; i < 10; i++) {
			int[] some = picture(mc);
			HiddenTerrain.showAll = true;
			worst = Math.max(worst, changed(some, picture(mc)));
			HiddenTerrain.showAll = false;
			settle(mc);
		}
		LOGGER.info("[terrain] after a frame with no field of view: {} sections left out, at most {} pixels wrong", HiddenTerrain.skipped, worst);
		check(worst <= FEW, worst + " pixels were missing after a frame with no field of view");
		check(HiddenTerrain.skipped > 0, "nothing was left out after a frame with no field of view");
	}

	/** Pigs, armour stands and chests behind the wall go; the glowing one and the named one stay. */
	private static void things(Minecraft mc) {
		int hidden = 0, stay = 0;
		for (Entity entity : mc.level.entitiesForRendering()) {
			if (!(entity instanceof Pig) && !(entity instanceof ArmorStand)) continue;
			boolean gone = HiddenThings.hides(entity, entity.getBoundingBox().inflate(0.5));
			if (entity.isCurrentlyGlowing() || entity.shouldShowName()) {
				stay++;
				check(!gone, "a mob that shows through the wall was left out");
			} else if (gone) {
				hidden++;
			}
		}
		long before = HiddenTerrain.things;
		int[] some = picture(mc);
		long left = HiddenTerrain.things - before;
		HiddenTerrain.showAll = true;
		int wrong = changed(some, picture(mc));
		HiddenTerrain.showAll = false;
		LOGGER.info("[terrain] mobs behind the wall: {} left out, {} show through it; {} mobs and chests left out over a few frames, {} pixels wrong",
				hidden, stay, left, wrong);
		check(stay == 2, stay + " mobs show through the wall instead of 2");
		check(hidden == 58, "only " + hidden + " mobs were left out");
		check(left > hidden, "no chests were left out");
		check(wrong <= FEW, wrong + " pixels were wrong with hidden mobs");
	}

	private static void settle(Minecraft mc) {
		for (int i = 0; i < 40; i++) {
			mc.renderFrame(true);
			sleep();
		}
	}

	private static void sleep() {
		try {
			Thread.sleep(5);
		} catch (InterruptedException e) {
			throw new IllegalStateException(e);
		}
	}

	/**
	 * Every other picture has nothing left out. The new hole may appear between any two of them, so a
	 * picture is only wrong when it is like neither the one before nor the one after.
	 */
	private static void opens(Minecraft mc, BlockPos middle, int size) {
		int[] closed = picture(mc);
		for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-size, -size, 0), middle.offset(size, size, 0))) {
			mc.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		}
		ArrayDeque<int[]> pictures = new ArrayDeque<>();
		int worst = 0, opened = -1;
		for (int i = 0; i < 40; i++) {
			HiddenTerrain.showAll = i % 2 == 0;
			pictures.add(picture(mc));
			if (opened < 0 && changed(closed, pictures.getLast()) > 1000) opened = i;
			if (pictures.size() < 3) continue;
			int[][] three = pictures.toArray(new int[0][]);
			if (i % 2 == 0) worst = Math.max(worst, Math.min(changed(three[0], three[1]), changed(three[1], three[2])));
			pictures.removeFirst();
		}
		HiddenTerrain.showAll = false;
		LOGGER.info("[terrain] a hole of {} blocks: shows from picture {}, at most {} pixels wrong", 2 * size + 1, opened, worst);
		check(opened >= 0, "the hole never showed");
		check(worst <= FEW, worst + " pixels were missing behind the new hole");
	}

	private static int[] picture(Minecraft mc) {
		int[][] pixels = new int[1][];
		mc.renderFrame(true);
		Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
			try (image) {
				pixels[0] = image.getPixels();
			}
		});
		// The graphics card hands it over a few frames later.
		for (int i = 0; i < 1000 && pixels[0] == null; i++) mc.renderFrame(true);
		return Objects.requireNonNull(pixels[0], "no picture");
	}

	private static int changed(int[] one, int[] other) {
		int count = 0;
		for (int p = 0; p < one.length; p++) if (one[p] != other[p]) count++;
		return count;
	}

	private static void check(boolean fine, String problem) {
		if (!fine) throw new AssertionError("FastTerrain: " + problem);
	}
}
