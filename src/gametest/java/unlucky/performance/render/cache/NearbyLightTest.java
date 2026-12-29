package unlucky.performance.render.cache;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unlucky.performance.Features;
import unlucky.performance.feature.FrameSaver;
import unlucky.performance.util.SpeedTrialCheck;

/** Remembered light, shadows and sound positions always equal what the game would work out now. */
public final class NearbyLightTest {
	private static final Logger LOGGER = LoggerFactory.getLogger("unlucky-performance-test");
	private static int compared, shadows;

	public static void run(ClientGameTestContext context, TestServerContext server) {
		FrameSaver saver = Features.FRAME_SAVER;
		boolean on = saver.isEnabled();
		double[] home = context.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getY(), mc.player.getZ(),
				mc.player.getYRot(), mc.player.getXRot()});
		int x = (int) Math.floor(home[0]), z = (int) Math.floor(home[2]), y = 200;
		String at = "%d %d %d ";
		try {
			context.runOnClient(mc -> {
				mc.gui.setScreen(null);
				saver.setEnabled(true);
			});
			server.runCommand("fill %d %d %d %d %d %d stone".formatted(x - 8, y - 1, z - 8, x + 8, y - 1, z + 8));
			// The way to the far chunks and back is a long fall.
			server.runCommand("gamemode creative @p");
			server.runCommand("tp @p %d.5 %d %d.5 0 0".formatted(x, y, z));
			for (int i = 0; i < 12; i++) {
				server.runCommand(("setblock " + at + "%s").formatted(x - 6 + i, y, z + 6, i % 3 == 0 ? "chest" : i % 3 == 1 ? "shulker_box" : "ender_chest"));
				server.runCommand(("summon cow " + at + "{Tags:[\"nl\"],NoAI:1b,Silent:1b}").formatted(x - 6 + i, y, z + 3));
			}
			context.waitTicks(40);
			long before = NearbyLight.reused;
			check(context, saver, "start", 3);
			require(NearbyLight.reused > before, "Answers are reused");
			require(compared > 12 && shadows > 12, "Chests and shadows were compared: " + compared + ", " + shadows);
			String[][] steps = {
					{"glowstone", "setblock " + at + "glowstone", "0", "0", "4"},
					{"no glowstone", "setblock " + at + "air", "0", "0", "4"},
					{"night", "time set midnight"},
					{"torch at night", "setblock " + at + "torch", "1", "0", "4"},
					{"no torch", "setblock " + at + "air", "1", "0", "4"},
					{"day", "time set noon"},
					{"roof", "fill " + at + "%d %d %d stone", "-8", "4", "-8", "8", "4", "8"},
					{"no roof", "fill " + at + "%d %d %d air", "-8", "4", "-8", "8", "4", "8"},
					{"floor of slabs", "fill " + at + "%d %d %d stone_slab", "-8", "-1", "3", "8", "-1", "3"},
					{"floor of glass", "fill " + at + "%d %d %d glass", "-8", "-1", "3", "8", "-1", "3"},
					{"floor of pistons", "fill " + at + "%d %d %d piston[facing=up]", "-8", "-1", "3", "8", "-1", "3"},
					{"power under them", "fill " + at + "%d %d %d redstone_block", "-8", "-2", "3", "8", "-2", "3"},
					{"no power", "fill " + at + "%d %d %d air", "-8", "-2", "3", "8", "-2", "3"},
					{"floor of shulker boxes", "fill " + at + "%d %d %d shulker_box", "-8", "-1", "3", "8", "-1", "3"},
					{"no floor", "fill " + at + "%d %d %d air", "-8", "-1", "3", "8", "-1", "3"},
			};
			for (String[] step : steps) {
				Object[] places = new Object[step.length - 2];
				for (int i = 0; i < places.length; i++) places[i] = Integer.parseInt(step[i + 2]) + (i % 3 == 0 ? x : i % 3 == 1 ? y : z);
				server.runCommand(step[1].formatted(places));
				check(context, saver, step[0], 12);
			}
			// Chunks go and come back.
			server.runCommand("tp @p %d %d %d".formatted(x + 2000, y, z));
			context.waitTicks(40);
			server.runCommand("setblock %d %d %d glowstone".formatted(x, y, z + 4));
			server.runCommand("tp @p %d.5 %d %d.5 0 0".formatted(x, y, z));
			check(context, saver, "chunks loaded again", 60);
			LOGGER.info("[light] {} chests and {} shadows equal the game's, {} answers reused", compared, shadows, NearbyLight.reused - before);
			require(context.computeOnClient(mc -> mc.player.isAlive() && !mc.player.isRemoved()), "The player is alive");
			sound(context);
			SpeedTrialCheck.run(context, saver);
		} finally {
			context.runOnClient(mc -> saver.setEnabled(on));
			server.runCommand("kill @e[tag=nl]");
			server.runCommand("time set noon");
			server.runCommand("fill %d %d %d %d %d %d air".formatted(x - 8, y - 2, z - 8, x + 8, y + 4, z + 8));
			server.runCommand("kill @e[type=item]");
			server.runCommand(String.format(Locale.ROOT, "tp @p %f %f %f %f %f", home[0], home[1], home[2], home[3], home[4]));
			context.waitTicks(20);
		}
	}

	/** Every tick, so that a change is caught on its way too. */
	private static void check(ClientGameTestContext context, FrameSaver saver, String step, int ticks) {
		for (int tick = 0; tick < ticks; tick++) {
			context.waitTick();
			String name = step + ", tick " + tick;
			context.runOnClient(mc -> {
				BlockPos middle = mc.player.blockPosition();
				for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-8, -2, -8), middle.offset(8, 4, 8))) {
					var chest = mc.level.getBlockEntity(pos);
					if (chest == null) continue;
					int[] light = new int[2];
					for (int way = 0; way < 2; way++) {
						saver.setEnabled(way == 1);
						BlockEntityRenderState state = new BlockEntityRenderState();
						BlockEntityRenderState.extractBase(chest, state, null);
						light[way] = state.lightCoords;
					}
					require(light[0] == light[1], name + ": light at " + pos + " is " + light[0] + ", remembered " + light[1]);
					compared++;
				}
				for (Entity entity : mc.level.entitiesForRendering()) {
					List<List<Object>> found = new ArrayList<>();
					for (int way = 0; way < 2; way++) {
						saver.setEnabled(way == 1);
						found.add(new ArrayList<>(mc.levelRenderer.entityRenderDispatcher().extractEntity(entity, 0.5f).shadowPieces));
					}
					require(found.get(0).equals(found.get(1)), name + ": shadow of " + entity + " is " + found.get(0) + ", remembered " + found.get(1));
					shadows += found.get(0).size();
				}
				saver.setEnabled(true);
			});
		}
	}

	/** The listener follows the camera, also after the sound engine started again. */
	private static void sound(ClientGameTestContext context) {
		for (int turn = 0; turn < 4; turn++) {
			float yaw = turn / 2 * 90;
			boolean restart = turn == 3;
			context.runOnClient(mc -> {
				mc.player.setYRot(yaw);
				if (restart) mc.getSoundManager().reload();
			});
			context.waitTicks(10);
			// The sound thread may be busy for a moment, but nothing on its way to it may get lost.
			for (int tick = 0; tick < 60 && !context.computeOnClient(NearbyLightTest::heardFromCamera); tick++) context.waitTick();
			context.runOnClient(mc -> require(heardFromCamera(mc), "Sounds are heard from the camera: "
					+ mc.getSoundManager().getListenerTransform() + " instead of " + mc.gameRenderer.mainCamera().position()
					+ ", " + mc.gameRenderer.mainCamera().forwardVector()));
		}
	}

	private static boolean heardFromCamera(Minecraft mc) {
		var camera = mc.gameRenderer.mainCamera();
		var heard = mc.getSoundManager().getListenerTransform();
		return heard.position().distanceTo(camera.position()) < 0.01 && heard.forward().distanceTo(new Vec3(camera.forwardVector())) < 0.01;
	}

	private static void require(boolean condition, String message) {
		if (!condition) throw new AssertionError("Remembered light: " + message);
	}
}
