package unlucky.performance.hud;

import java.util.ArrayList;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unlucky.performance.UnluckyPerformance;
import unlucky.performance.feature.FrameSaver;

/** With FrameSaver on, the whole picture has to stay what it was: the game's HUD, the mobs and every ESP. */
public final class GameHudCheck {
	private static final Logger LOGGER = LoggerFactory.getLogger("unlucky-performance-test");
	/** Rounding once into the texture and once onto the screen costs a step or two. */
	private static final int TOLERANCE = 4;

	private static final int STILL_PICTURES = 6;

	private GameHudCheck() {}

	public static void run(ClientGameTestContext context, TestServerContext server, FrameSaver module) {
		String[] setup = {"gamemode survival @p", "effect give @p speed 1000 1", "effect give @p absorption 1000 1", "damage @p 5",
				"xp set @p 12 levels", "xp set @p 9 points", "item replace entity @p hotbar.0 with diamond_sword[damage=700]",
				"item replace entity @p hotbar.3 with stone 37", "item replace entity @p hotbar.8 with golden_apple 5",
				"item replace entity @p weapon.offhand with shield", "item replace entity @p armor.chest with iron_chestplate",
				"bossbar add unlucky-performance:fs \"Boss\"", "bossbar set unlucky-performance:fs players @p", "bossbar set unlucky-performance:fs value 40",
				"scoreboard objectives add fs dummy \"Scores\"", "scoreboard players set Someone fs 3", "scoreboard players set @p fs 8",
				"scoreboard objectives setdisplay sidebar fs", "scoreboard objectives setdisplay list fs",
				"tellraw @p {\"text\":\"A chat line\",\"color\":\"gold\"}", "title @p times 0 2000 0", "title @p subtitle \"Subtitle\"",
				"title @p title {\"text\":\"Title\",\"color\":\"aqua\"}",
				"execute at @p run summon item ~1 ~1 ~4 {Tags:[\"fs\"],Item:{id:\"diamond\",count:3},NoGravity:1b,PickupDelay:32767s}",
				"execute at @p run setblock ~-2 ~ ~5 white_banner", "tick freeze"};
		boolean hidden = context.computeOnClient(mc -> mc.gui.hud.isHidden());
		int scale = context.computeOnClient(mc -> mc.options.guiScale().get());
		int[] size = context.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
		try {
			for (String command : setup) server.runCommand(command);
			context.runOnClient(mc -> {
				HudCache.ignoreFrameRate = true;
				module.setEnabled(true);
			});
			context.waitTicks(40);
			context.runOnClient(mc -> mc.gui.toastManager().clear());
			context.waitTicks(10);
			Path all = check(context, module, "all", true);
			server.runCommand("title @p clear");
			server.runCommand("title @p actionbar \"Action bar\"");
			context.waitTicks(5);
			differs(all, check(context, module, "changed", true));
			context.runOnClient(mc -> mc.options.keyPlayerList.setDown(true));
			check(context, module, "players", true);
			context.runOnClient(mc -> mc.options.keyPlayerList.setDown(false));
			context.runOnClient(mc -> mc.gui.setScreen(new InventoryScreen(mc.player)));
			context.waitTicks(3);
			check(context, module, "inventory", true);
			context.runOnClient(mc -> mc.gui.setScreen(new ChatScreen("typing", false)));
			context.waitTicks(10);
			check(context, module, "chat", true);
			context.runOnClient(mc -> mc.gui.setScreen(null));
			context.runOnClient(mc -> mc.options.guiScale().set(scale == 1 ? 2 : 1));
			context.waitTicks(10);
			check(context, module, "scale", true);
			context.runOnClient(mc -> mc.options.guiScale().set(scale));
			// An odd size, so the last GUI unit reaches past the edge.
			// Several times in a row: the graphics card still draws with the pictures being replaced.
			for (int i = 0; i < 10; i++) {
				drawAt(context, 640 - i, 400 + i);
				context.waitTick();
				drawAt(context, size[0], size[1]);
				context.waitTick();
			}
			drawAt(context, 701, 433);
			context.waitTicks(10);
			check(context, module, "resized", true);
			drawAt(context, size[0], size[1]);
			context.waitTicks(10);
			context.runOnClient(mc -> hide(mc, true));
			check(context, module, "hidden", false);
			context.runOnClient(mc -> hide(mc, hidden));
			check(context, module, "plain", true);
		} finally {
			context.runOnClient(mc -> {
				HudCache.ignoreFrameRate = false;
				module.particles.set(true);
				module.entities.set(true);
				module.hud.set(true);
				mc.options.keyPlayerList.setDown(false);
				mc.gui.setScreen(null);
				mc.options.guiScale().set(scale);
				hide(mc, hidden);
			});
			for (String command : new String[] {"execute at @p run setblock ~-2 ~ ~5 air", "tick unfreeze", "title @p clear", "title @p reset", "bossbar remove unlucky-performance:fs",
					"scoreboard objectives remove fs", "effect clear @p", "clear @p", "xp set @p 0 levels", "xp set @p 0 points",
					"gamemode creative @p"}) {
				server.runCommand(command);
			}
			context.waitTicks(5);
		}
	}

	/**
	 * Changes the size the game draws at, not the real window: 26.4.1 loses the graphics card on the second
	 * real resize in a test run, also without this mod.
	 */
	private static void drawAt(ClientGameTestContext context, int width, int height) {
		context.runOnClient(mc -> {
			mc.getWindow().setWidth(width);
			mc.getWindow().setHeight(height);
			mc.resizeGui();
		});
	}

	private static Path check(ClientGameTestContext context, FrameSaver module, String name, boolean stored) {
		return context.computeOnClient(mc -> {
			try (NativeImage before = shot(mc, module, false); NativeImage saved = shot(mc, module, true)) {
				boolean active = UnluckyPerformance.GAME_HUD.active();
				// Several, to tell what moves by itself.
				List<NativeImage> after = new ArrayList<>();
				try {
					for (int i = 0; i < STILL_PICTURES; i++) after.add(shot(mc, module, false));
					Path folder = mc.gameDirectory.toPath().resolve("screenshots");
					Files.createDirectories(folder);
					Path file = folder.resolve("framesaver_" + name + "_off.png");
					before.writeToFile(file);
					saved.writeToFile(folder.resolve("framesaver_" + name + "_on.png"));
					for (int i = 0; i < after.size(); i++) after.get(i).writeToFile(folder.resolve("framesaver_" + name + "_still" + i + ".png"));
					int moved = 0, wrong = 0, worst = 0, total = before.getWidth() * before.getHeight();
					for (int y = 0; y < before.getHeight(); y++) {
						for (int x = 0; x < before.getWidth(); x++) {
							int color = before.getPixel(x, y);
							int px = x, py = y;
							if (after.stream().anyMatch(picture -> picture.getPixel(px, py) != color)) {
								moved++;
								continue;
							}
							int difference = difference(color, saved.getPixel(x, y));
							worst = Math.max(worst, difference);
							if (difference > TOLERANCE) wrong++;
						}
					}
					LOGGER.info("[framesaver] picture {}: {} of {} pixels moving, {} wrong, by up to {}, HUD {}", name, moved, total, wrong, worst,
							active ? "from the texture" : "direct");
					require(active == stored, name + ": the HUD came from " + (active ? "the texture" : "the game"));
					require(moved < total / 20, name + ": the scene stands still: " + moved);
					require(wrong == 0, name + ": " + wrong + " pixels differ, by up to " + worst);
					return file;
				} finally {
					after.forEach(NativeImage::close);
				}
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
		});
	}

	private static NativeImage shot(Minecraft mc, FrameSaver module, boolean on) {
		module.particles.set(on);
		module.entities.set(on);
		module.hud.set(on);
		for (int i = 0; i < 5; i++) mc.renderFrame(true);
		NativeImage[] picture = new NativeImage[1];
		Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> picture[0] = image);
		for (int i = 0; i < 200 && picture[0] == null; i++) mc.renderFrame(true);
		require(picture[0] != null, "The picture arrived");
		return picture[0];
	}

	private static void hide(Minecraft mc, boolean hidden) {
		if (mc.gui.hud.isHidden() != hidden) mc.gui.hud.toggle();
	}

	private static void differs(Path one, Path other) {
		require(changed(one, other) > 500, "The HUD changed, but the picture did not");
	}

	private static int changed(Path one, Path other) {
		try (NativeImage a = NativeImage.read(Files.readAllBytes(one)); NativeImage b = NativeImage.read(Files.readAllBytes(other))) {
			int different = 0;
			for (int y = 0; y < a.getHeight(); y++) {
				for (int x = 0; x < a.getWidth(); x++) if (difference(a.getPixel(x, y), b.getPixel(x, y)) > TOLERANCE) different++;
			}
			return different;
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private static int difference(int a, int b) {
		int worst = 0;
		for (int shift = 0; shift < 24; shift += 8) worst = Math.max(worst, Math.abs((a >> shift & 255) - (b >> shift & 255)));
		return worst;
	}

	private static void require(boolean condition, String message) {
		if (!condition) throw new AssertionError("FrameSaver: " + message);
	}
}
