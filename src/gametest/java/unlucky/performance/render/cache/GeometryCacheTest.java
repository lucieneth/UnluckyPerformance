package unlucky.performance.render.cache;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.NativeImage;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.decoration.ItemFrame;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unlucky.performance.Features;
import unlucky.performance.feature.GeometryCache;
import unlucky.performance.feature.ItemFrames;
import unlucky.performance.feature.MultiThread;
import unlucky.performance.settings.Feature;

/** Reused shapes have to give the same picture, also from elsewhere and after chests and frames change. */
public final class GeometryCacheTest {
	private static final Logger LOGGER = LoggerFactory.getLogger("unlucky-performance-test");
	private static final String[] ITEMS = {"diamond_pickaxe", "grass_block", "oak_stairs", "apple"};
	private static final String[] ROW = {"chest[facing=north,type=left]", "chest[facing=north,type=right]", "chest[facing=north]",
			"ender_chest[facing=north]", "trapped_chest[facing=north,type=left]", "trapped_chest[facing=north,type=right]",
			"waxed_copper_chest[facing=north]", "chest[facing=west]", "shulker_box[facing=up]", "chest[facing=east]",
			"ender_chest[facing=south]", "chest[facing=south]"};

	public static void run(ClientGameTestContext context, TestServerContext server) {
		var module = Features.GEOMETRY_CACHE;
		Feature[] others = {Features.MULTI_THREAD, Features.ITEM_FRAMES};
		boolean[] on = new boolean[others.length];
		for (int i = 0; i < on.length; i++) on[i] = others[i].isEnabled();
		boolean wasOn = module.isEnabled(), terrain = module.terrain.get(), quick = module.quick.get();
		double[] home = context.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getY(), mc.player.getZ(),
				mc.player.getYRot(), mc.player.getXRot()});
		boolean vignette = context.computeOnClient(mc -> mc.options.vignette().get());
		int x = (int) Math.floor(home[0]), z = (int) Math.floor(home[2]), y = 180;
		try {
			context.runOnClient(mc -> {
				mc.options.vignette().set(false);
				mc.gui.setScreen(null);
				module.terrain.set(false);
				for (Feature other : others) other.setEnabled(false);
				mc.gui.toastManager().clear();
				if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle();
			});
			server.runCommand("fill %d %d %d %d %d %d stone".formatted(x - 4, y - 1, z - 2, x + 4, y - 1, z + 2));
			server.runCommand("fill %d %d %d %d %d %d white_concrete".formatted(x - 12, y - 5, z + 12, x + 12, y + 9, z + 12));
			server.runCommand("tp @p %d.5 %d %d.5 0 0".formatted(x, y, z));
			context.waitTicks(60);
			server.runOnServer(s -> {
				var source = s.createCommandSourceStack().withSuppressedOutput();
				int n = 0;
				for (int dy = -5; dy <= 9; dy++) {
					for (int dx = -12; dx < 0; dx++) {
						s.getCommands().performPrefixedCommand(source, "setblock %d %d %d %s"
								.formatted(x + dx, y + dy, z + 11, ROW[dx + 12]));
					}
					for (int dx = 0; dx <= 12; dx++, n++) {
						s.getCommands().performPrefixedCommand(source, "summon %s %d %d %d {Facing:2b,Tags:[\"gc\"],ItemRotation:%db,Item:{id:\"%s\",count:1}}"
								.formatted(n % 3 == 0 ? "glow_item_frame" : "item_frame", x + dx, y + dy, z + 11, n % 8, ITEMS[n % ITEMS.length]));
					}
				}
				// Light that differs from chest to chest.
				s.getCommands().performPrefixedCommand(source, "setblock %d %d %d torch".formatted(x - 6, y, z + 2));
			});
			settle(context, server);

			Path first = check(context, module, "start");
			require(RenderCache.frameHits > 0, "Item frames shared their model");
			require(RenderCache.modelHits > 0, "Kept models were drawn");
			require(RenderCache.chestHits > 0, "Chests remembered their other half");

			context.runOnClient(mc -> module.setEnabled(true));
			context.waitTicks(3);
			server.runCommand("tick unfreeze");
			server.runCommand(String.format(Locale.ROOT, "tp @p %f %d %f 4 -3", x + 1.83, y, z + 1.27));
			settle(context, server);
			differs(first, check(context, module, "moved", ROUNDED), "The player moved");

			server.runCommand("tick unfreeze");
			server.runCommand("tp @p %d.5 %d %d.5 0 0".formatted(x, y, z));
			settle(context, server);
			Path back = check(context, module, "back");
			context.runOnClient(mc -> module.setEnabled(true));
			context.waitTicks(3);
			server.runCommand("tick unfreeze");
			// Every kind of change while the cache is on: a lid, a lost half, another direction, light and a turned item.
			context.runOnClient(mc -> {
				for (int dy = 0; dy < 3; dy++) {
					mc.level.getBlockEntity(new BlockPos(x - 12, y + dy, z + 11)).triggerEvent(1, 1);
					mc.level.getBlockEntity(new BlockPos(x - 10, y + dy, z + 11)).triggerEvent(1, 1);
				}
			});
			server.runCommand("setblock %d %d %d air".formatted(x - 8, y + 1, z + 11));
			server.runCommand("setblock %d %d %d chest[facing=east]".formatted(x - 5, y + 1, z + 11));
			server.runCommand("setblock %d %d %d glowstone".formatted(x - 6, y + 3, z + 8));
			server.runCommand("execute as @e[tag=gc] run data merge entity @s {ItemRotation:3b}");
			settle(context, server);
			differs(back, check(context, module, "changed"), "Chests and frames changed");
			chestsInTerrain(context, server, module, x, y, z);
			quickFrames(context, server, module, x, y, z);
		} finally {
			server.runCommand("tick unfreeze");
			context.runOnClient(mc -> {
				module.setEnabled(wasOn);
				module.terrain.set(terrain);
				module.quick.set(quick);
				for (int i = 0; i < on.length; i++) others[i].setEnabled(on[i]);
				mc.options.vignette().set(vignette);
				if (mc.gui.hud.isHidden()) mc.gui.hud.toggle();
			});
			server.runCommand("kill @e[tag=gc]");
			server.runCommand("fill %d %d %d %d %d %d air".formatted(x - 12, y - 5, z - 2, x + 12, y + 9, z + 12));
			server.runCommand("kill @e[type=item]");
			server.runCommand(String.format(Locale.ROOT, "tp @p %f %f %f %f %f", home[0], home[1], home[2], home[3], home[4]));
			context.waitTicks(10);
		}
	}

	/** Closed chests leave the list of separately drawn things, look the same, and come back while they are open. */
	private static void chestsInTerrain(ClientGameTestContext context, TestServerContext server, GeometryCache module,
			int x, int y, int z) {
		for (String harmless : new String[] { "optifine/gui/container/chest/ender.png", "optifine/cit/armor/chestplate.properties",
				"optifine/cem/pig.jem", "textures/entity/chest/normal.png", "textures/entity/chest/copper_oxidized_left.png" }) {
			require(!TerrainChests.changesModel(harmless, "chest"), harmless + " switched the chests off");
		}
		for (String model : new String[] { "optifine/cem/chest.jem", "emf/cem/ender_chest.jem", "optifine/random/entity/chest/normal2.png",
				"textures/entity/chest/normal2.png", "textures/entity/chest/normal_e.png", "textures/entity/chest/normal.properties" }) {
			require(TerrainChests.changesModel(model, "chest"), model + " did not switch the chests off");
		}
		server.runCommand("tick unfreeze");
		// Lights flicker from tick to tick, and these pictures are taken in different ones.
		server.runCommand("setblock %d %d %d air".formatted(x - 6, y, z + 2));
		server.runCommand("setblock %d %d %d air".formatted(x - 6, y + 3, z + 8));
		BlockPos doubled = new BlockPos(x - 12, y + 1, z + 11), partner = doubled.east();
		BlockPos ender = new BlockPos(x - 9, y + 1, z + 11), shulker = new BlockPos(x - 4, y + 1, z + 11);
		context.runOnClient(mc -> {
			module.setEnabled(true);
			for (int dy = 0; dy < 3; dy++) {
				mc.level.getBlockEntity(new BlockPos(x - 12, y + dy, z + 11)).triggerEvent(1, 0);
				mc.level.getBlockEntity(new BlockPos(x - 10, y + dy, z + 11)).triggerEvent(1, 0);
			}
		});
		// Real light, without the test world's sun moving.
		settle(context, server);
		int separate = drawn(context);
		Path ordinary = picture(context, "chests_separate");
		require(separate > 100, "Chests are drawn one by one without the setting: " + separate);

		terrain(context, server, module, true);
		require(TerrainChests.active(), "Chest models were made");
		require(drawn(context) == 0, "No closed chest is drawn on its own: " + drawn(context));
		similar(ordinary, picture(context, "chests_terrain"), "closed chests");

		context.runOnClient(mc -> {
			for (BlockPos pos : List.of(doubled, ender, shulker)) mc.level.getBlockEntity(pos).triggerEvent(1, 1);
		});
		server.runCommand("tick unfreeze");
		settle(context, server);
		int open = drawn(context);
		require(open == 4, "Both halves, the ender chest and the shulker box are drawn on their own: " + open);
		Path opened = picture(context, "open_terrain");
		differs(ordinary, opened, "Chests opened");
		require(context.computeOnClient(mc -> ((LidLookup) mc.level.getBlockEntity(partner)).unlucky$moving()),
				"The other half follows");

		terrain(context, server, module, false);
		similar(picture(context, "open_separate"), opened, "open chests");
		terrain(context, server, module, true);

		context.runOnClient(mc -> {
			for (BlockPos pos : List.of(doubled, ender, shulker)) mc.level.getBlockEntity(pos).triggerEvent(1, 0);
		});
		server.runCommand("tick unfreeze");
		settle(context, server);
		require(drawn(context) == 0, "Closed chests went back into the terrain: " + drawn(context));
		similar(ordinary, picture(context, "chests_closed"), "chests closed again");

		// A broken half leaves nothing behind and the other one becomes a single chest.
		server.runCommand("tick unfreeze");
		server.runCommand("setblock %d %d %d air".formatted(x - 12, y + 1, z + 11));
		settle(context, server);
		Path broken = picture(context, "broken_terrain");
		terrain(context, server, module, false);
		similar(picture(context, "broken_separate"), broken, "a broken half");
		context.runOnClient(mc -> module.setEnabled(false));
		context.waitTicks(20);
		require(!TerrainChests.active(), "Nothing is kept with the module off");
	}

	/** The shared checks answer like the game for every frame from everywhere, and leave everything that marks frames alone. */
	private static void quickFrames(ClientGameTestContext context, TestServerContext server, GeometryCache module,
			int x, int y, int z) {
		server.runCommand("tick unfreeze");
		// Frames on section borders, on other walls, a map, a glowing one and one with a name.
		server.runOnServer(s -> {
			var source = s.createCommandSourceStack().withSuppressedOutput();
			String[] extra = {"%d %d %d {Facing:3b,Tags:[\"gc\"],Fixed:1b}".formatted(x + 3, y + 2, z + 13),
					"%d %d %d {Facing:1b,Tags:[\"gc\"],Fixed:1b,Item:{id:\"apple\",count:1}}".formatted(x + 1, y, z + 3),
					"%d %d %d {Facing:2b,Tags:[\"gc\"],Fixed:1b,Item:{id:\"filled_map\",count:1,components:{\"map_id\":0}}}".formatted(x + 2, y + 3, z + 4),
					"%d %d %d {Facing:1b,Tags:[\"gc\"],Fixed:1b,Glowing:1b,Item:{id:\"apple\",count:1}}".formatted(x - 1, y, z + 4),
					"%d %d %d {Facing:4b,Tags:[\"gc\"],Fixed:1b,Item:{id:\"apple\",count:1,components:{\"custom_name\":\"Named\"}}}".formatted(x + 3, y + 1, z + 5)};
			for (String frame : extra) s.getCommands().performPrefixedCommand(source, "summon item_frame " + frame);
			for (int corner = 0; corner < 8; corner++) {
				s.getCommands().performPrefixedCommand(source, "summon item_frame %d %d %d {Facing:%db,Tags:[\"gc\"],Fixed:1b}".formatted(
						(x & ~15) + ((corner & 1) == 0 ? 0 : 15), (y & ~15) + ((corner & 2) == 0 ? 0 : 15),
						(z & ~15) + ((corner & 4) == 0 ? 0 : 15), corner % 6));
			}
		});
		context.runOnClient(mc -> {
			module.setEnabled(true);
			module.quick.set(true);
		});
		settle(context, server);

		ItemFrames cull = Features.ITEM_FRAMES;
		int[] seen = context.computeOnClient(mc -> {
			float yaw = mc.player.getYRot(), pitch = mc.player.getXRot();
			int asked = 0, visible = 0, hidden = 0;
			for (int turn = 0; turn < 72; turn++) {
				mc.player.setYRot(turn * 35f);
				mc.player.yRotO = turn * 35f;
				mc.player.setXRot((turn % 7 - 3) * 25f);
				mc.player.xRotO = (turn % 7 - 3) * 25f;
				cull.setEnabled(turn % 3 == 0);
				mc.renderFrame(true);
				var frustum = mc.gameRenderer.mainCamera().getCullFrustum();
				var at = mc.gameRenderer.mainCamera().position();
				var dispatcher = mc.levelRenderer.entityRenderDispatcher();
				float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
				for (var entity : mc.level.entitiesForRendering()) {
					if (!(entity instanceof ItemFrame frame)) continue;
					boolean game = dispatcher.shouldRender(frame, frustum, at.x, at.y, at.z, partial);
					FrameLookup.begin(frustum);
					int quick = FrameLookup.visible(frame, frustum, at.x, at.y, at.z);
					boolean ours = dispatcher.shouldRender(frame, frustum, at.x, at.y, at.z, partial);
					FrameLookup.end();
					require(ours == game, frame + " at turn " + turn + ": the game says " + game + ", the shared check " + quick);
					if (quick < 0) continue;
					asked++;
					if (quick == 1) visible++;
					else hidden++;
				}
			}
			cull.setEnabled(false);
			mc.player.setYRot(yaw);
			mc.player.yRotO = yaw;
			mc.player.setXRot(pitch);
			mc.player.xRotO = pitch;
			return new int[] {asked, visible, hidden};
		});
		LOGGER.info("[geometry] shared checks: {} answers equal, {} in view, {} not", seen[0], seen[1], seen[2]);
		require(seen[1] > 1000 && seen[2] > 1000, "Frames were both in view and out of it");

		// A kept look goes at once when the frame changes, and maps, glowing and named frames never get one.
		context.runOnClient(mc -> {
			mc.renderFrame(true);
			var frustum = mc.gameRenderer.mainCamera().getCullFrustum();
			var dispatcher = mc.levelRenderer.entityRenderDispatcher();
			int kept = 0;
			for (var entity : mc.level.entitiesForRendering()) {
				if (!(entity instanceof ItemFrame frame)) continue;
				FrameLookup.begin(frustum);
				var state = dispatcher.extractEntity(frame, 1);
				if (FrameLookup.look(frame) == state) {
					kept++;
					require(state.outlineColor == 0 && !frame.isCurrentlyGlowing() && state.nameTag == null
							&& ((net.minecraft.client.renderer.entity.state.ItemFrameRenderState) state).mapId == null, "An unusual frame was kept");
					int rotation = frame.getRotation();
					frame.setRotation(rotation + 1);
					require(FrameLookup.look(frame) == null, "A turned frame is worked out again");
					frame.setRotation(rotation);
					var item = frame.getItem();
					frame.setItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK), false);
					require(FrameLookup.look(frame) == null, "Another item is worked out again");
					frame.setItem(item, false);
				}
				FrameLookup.end();
			}
			require(kept > 100, "Looks are kept: " + kept);
			require(FrameLookup.look(mc.level.entitiesForRendering().iterator().next() instanceof ItemFrame f ? f
					: new ItemFrame(mc.level, mc.player.blockPosition(), net.minecraft.core.Direction.NORTH)) == null, "Nothing is reused outside the pass");
		});

		check(context, module, "quick");
	}

	private static void terrain(ClientGameTestContext context, TestServerContext server, GeometryCache module, boolean on) {
		context.runOnClient(mc -> module.terrain.set(on));
		// The whole terrain is built again.
		context.waitTicks(40);
	}

	private static int drawn(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			mc.renderFrame(true);
			return RenderCache.blockEntities;
		});
	}

	private static Path picture(ClientGameTestContext context, String name) {
		return context.computeOnClient(mc -> {
			Path file = mc.gameDirectory.toPath().resolve("screenshots").resolve("geometry_" + name + ".png");
			try (NativeImage image = shot(mc)) {
				image.writeToFile(file);
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
			return file;
		});
	}

	/**
	 * Terrain textures are smoothed with distance and those of chests are not, so single pixels differ.
	 * Averages of small squares only differ when a shape, a texture or the light does.
	 */
	private static void similar(Path one, Path other, String what) {
		int size = 6;
		try (NativeImage a = NativeImage.read(Files.readAllBytes(one)); NativeImage b = NativeImage.read(Files.readAllBytes(other))) {
			int squares = 0, far = 0, most = 0;
			long difference = 0;
			for (int py = 0; py + size <= a.getHeight(); py += size) {
				for (int px = 0; px + size <= a.getWidth(); px += size, squares++) {
					int worst = 0;
					for (int shift = 0; shift < 24; shift += 8) {
						int sum = 0;
						for (int i = 0; i < size * size; i++) {
							int sx = px + i % size, sy = py + i / size;
							sum += (a.getPixel(sx, sy) >> shift & 255) - (b.getPixel(sx, sy) >> shift & 255);
						}
						worst = Math.max(worst, Math.abs(sum) / (size * size));
					}
					difference += worst;
					most = Math.max(most, worst);
					if (worst > 16) far++;
				}
			}
			LOGGER.info("[geometry] {}: {} of {} squares differ clearly, by {} on average and {} at most", what, far, squares,
					Math.round(100.0 * difference / squares) / 100.0, most);
			require(far < squares / 200, what + " look different: " + far + " of " + squares);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	static void settle(ClientGameTestContext context, TestServerContext server) {
		context.waitTicks(40);
		server.runCommand("tick freeze");
		context.waitTicks(5);
	}

	/**
	 * A kept model adds its place in the world on its own, which rounds once more than the game does. Away from whole
	 * and half blocks that is about a millionth of a block, and a pixel right on an edge can fall on its other side.
	 * 45 random places gave 4 single pixels at most. Anything really wrong covers far more.
	 */
	private static final int ROUNDED = 8;

	private static Path check(ClientGameTestContext context, GeometryCache module, String name) {
		return check(context, module, name, 0);
	}

	/** The scene off, on and off again, all within one tick: torches flicker from tick to tick. Returns the ordinary picture. */
	private static Path check(ClientGameTestContext context, GeometryCache module, String name, int allowed) {
		return context.computeOnClient(mc -> {
			MultiThread threads = Features.MULTI_THREAD;
			// Cached first: switching off empties the cache, and what it kept from before the change is the point.
			try (NativeImage cached = shot(mc, module, true); NativeImage before = shot(mc, module, false);
					NativeImage again = shot(mc, module, true); NativeImage both = shot(mc, module, threads);
					NativeImage after = shot(mc, module, false)) {
				Path folder = mc.gameDirectory.toPath().resolve("screenshots");
				Files.createDirectories(folder);
				Path file = folder.resolve("geometry_" + name + "_off.png");
				before.writeToFile(file);
				cached.writeToFile(folder.resolve("geometry_" + name + "_on.png"));
				compare(name, before, cached, after, allowed);
				compare(name + " again", before, again, after, allowed);
				compare(name + " with threads", before, both, after, allowed);
				return file;
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
		});
	}

	private static NativeImage shot(Minecraft mc, GeometryCache module, MultiThread threads) {
		threads.setEnabled(true);
		try {
			return shot(mc, module, true);
		} finally {
			threads.setEnabled(false);
		}
	}

	private static NativeImage shot(Minecraft mc, GeometryCache module, boolean on) {
		module.setEnabled(on);
		// The first frames only collect what is worth keeping.
		for (int i = 0; i < 5; i++) mc.renderFrame(true);
		return shot(mc);
	}

	static NativeImage shot(Minecraft mc) {
		NativeImage[] picture = new NativeImage[1];
		Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> picture[0] = image);
		// The picture comes back from the graphics card a few frames later.
		for (int i = 0; i < 200 && picture[0] == null; i++) mc.renderFrame(true);
		require(picture[0] != null, "The picture arrived");
		return picture[0];
	}

	private static void compare(String name, NativeImage before, NativeImage cached, NativeImage after, int allowed) {
		int moved = 0, wrong = 0, worst = 0, total = before.getWidth() * before.getHeight();
		for (int py = 0; py < before.getHeight(); py++) {
			for (int px = 0; px < before.getWidth(); px++) {
				int color = before.getPixel(px, py), other = cached.getPixel(px, py);
				if (color != after.getPixel(px, py)) moved++;
				else if (color != other) {
					wrong++;
					for (int shift = 0; shift < 24; shift += 8) {
						worst = Math.max(worst, Math.abs((color >> shift & 255) - (other >> shift & 255)));
					}
				}
			}
		}
		LOGGER.info("[geometry] {}: {} of {} pixels moving, {} wrong, by up to {}", name, moved, total, wrong, worst);
		require(moved < total / 100, "The scene stands still: " + moved);
		require(wrong <= allowed, wrong + " pixels differ from the ordinary frame, " + name);
	}

	private static void differs(Path one, Path other, String what) {
		differs(one, other, what, 500);
	}

	private static void differs(Path one, Path other, String what, int least) {
		try (NativeImage a = NativeImage.read(Files.readAllBytes(one)); NativeImage b = NativeImage.read(Files.readAllBytes(other))) {
			int different = 0;
			for (int py = 0; py < a.getHeight(); py++) {
				for (int px = 0; px < a.getWidth(); px++) if (a.getPixel(px, py) != b.getPixel(px, py)) different++;
			}
			LOGGER.info("[geometry] {}: {} pixels changed", what, different);
			require(different > least, what + ", but the picture did not: " + different);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) throw new AssertionError("GeometryCache: " + message);
	}
}
