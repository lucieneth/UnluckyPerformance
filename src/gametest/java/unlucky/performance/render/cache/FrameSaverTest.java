package unlucky.performance.render.cache;

import java.util.List;
import java.util.Locale;
import java.util.Random;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unlucky.performance.Features;
import unlucky.performance.feature.FrameSaver;
import unlucky.performance.hud.GameHudCheck;
import unlucky.performance.settings.Feature;

/** Every shortcut has to give the game's own answer. */
public final class FrameSaverTest {
	private static final Logger LOGGER = LoggerFactory.getLogger("unlucky-performance-test");
	private static final String[] BLOCKS = {"stone", "oak_fence", "oak_stairs", "white_carpet", "stone_slab", "cobweb", "water",
			"cobblestone_wall", "shulker_box", "short_grass", "oak_trapdoor[open=true]", "moving_piston", "scaffolding", "snow[layers=3]",
			"powder_snow", "campfire", "end_rod", "light"};
	private static final String[] MOBS = {"cow", "sheep", "zombie", "chicken", "villager", "ghast", "armor_stand", "guardian", "bat", "pig"};

	public static void run(ClientGameTestContext context, TestServerContext server) {
		FrameSaver module = Features.FRAME_SAVER;
		Feature[] others = {Features.MULTI_THREAD, Features.GEOMETRY_CACHE};
		boolean[] on = new boolean[others.length];
		for (int i = 0; i < on.length; i++) on[i] = others[i].isEnabled();
		boolean wasOn = module.isEnabled();
		double[] home = context.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getY(), mc.player.getZ(),
				mc.player.getYRot(), mc.player.getXRot()});
		int x = (int) Math.floor(home[0]), z = (int) Math.floor(home[2]), y = 180;
		try {
			context.runOnClient(mc -> mc.gui.setScreen(null));
			server.runCommand("fill %d %d %d %d %d %d stone".formatted(x - 20, y - 1, z - 20, x + 20, y - 1, z + 20));
			server.runCommand("tp @p %d.5 %d %d.5 0 0".formatted(x, y, z));
			context.waitTicks(40);
			server.runOnServer(s -> {
				var source = s.createCommandSourceStack().withSuppressedOutput();
				Random random = new Random(7);
				for (int i = 0; i < 400; i++) {
					s.getCommands().performPrefixedCommand(source, "setblock %d %d %d %s".formatted(x + 4 + random.nextInt(16),
							y + random.nextInt(24), z + 4 + random.nextInt(16), BLOCKS[i % BLOCKS.length]));
				}
				for (int i = 0; i < 120; i++) {
					s.getCommands().performPrefixedCommand(source, "summon %s %d %d %d {Tags:[\"fs\"],NoAI:1b,NoGravity:1b%s}".formatted(
							MOBS[i % MOBS.length], x - 19 + random.nextInt(38), y + (i % 4 == 0 ? 6 : 0), z - 19 + random.nextInt(38),
							i % 10 == 0 ? ",Glowing:1b" : i % 10 == 1 ? ",leash:{X:%d,Y:%d,Z:%d}".formatted(x + 2, y, z + 2) : ""));
				}
				s.getCommands().performPrefixedCommand(source, "setblock %d %d %d oak_fence".formatted(x + 2, y, z + 2));
			});
			context.waitTicks(20);
			collisions(context, x, y, z);
			views(context, module);
			HeldWorldCheck.run(context, module, x, y, z);
			GameHudCheck.run(context, server, module);
		} finally {
			context.runOnClient(mc -> {
				module.setEnabled(wasOn);
				for (int i = 0; i < on.length; i++) others[i].setEnabled(on[i]);
				mc.particleEngine.clearParticles();
			});
			server.runCommand("kill @e[tag=fs]");
			// Two halves: one fill may only change 32,768 blocks.
			server.runCommand("fill %d %d %d %d %d %d air".formatted(x - 20, y - 1, z - 20, x + 20, y + 11, z + 20));
			server.runCommand("fill %d %d %d %d %d %d air".formatted(x - 20, y + 12, z - 20, x + 20, y + 24, z + 20));
			server.runCommand("kill @e[type=item]");
			server.runCommand(String.format(Locale.ROOT, "tp @p %f %f %f %f %f", home[0], home[1], home[2], home[3], home[4]));
			context.waitTicks(20);
		}
	}

	/** Wherever the shortcut says nothing is in the way, the game's own search must agree to the last bit. */
	private static void collisions(ClientGameTestContext context, int x, int y, int z) {
		int[] count = context.computeOnClient(mc -> {
			Random random = new Random(3);
			int open = 0, free = 0, stopped = 0;
			for (int i = 0; i < 400_000; i++) {
				// Around the blocks, at both ends of the world, and past the loaded chunks.
				double px = x + random.nextDouble() * 24, pz = z + random.nextDouble() * 24;
				double py = i % 20 == 0 ? mc.level.getMinY() - 3 + random.nextDouble() * 8
						: i % 20 == 1 ? mc.level.getMaxY() - 3 + random.nextDouble() * 8 : y - 3 + random.nextDouble() * 30;
				if (i % 20 == 2) px += 5000;
				if (i % 5 == 0) {
					px = Math.rint(px);
					py = Math.rint(py);
				}
				double size = i % 3 == 0 ? 0.25 : random.nextDouble() * 1.5;
				double reach = i % 7 == 0 ? 3 : 0.3;
				Vec3 way = new Vec3((random.nextDouble() - .5) * reach, (random.nextDouble() - .5) * reach, (random.nextDouble() - .5) * reach);
				AABB box = new AABB(px, py, pz, px + size, py + size, pz + size);
				Vec3 game = Entity.collideBoundingBox(CollisionContext.positionContext(py), way, box, mc.level, List.of());
				boolean moved = game.equals(way);
				if (!moved) stopped++;
				else free++;
				if (!OpenAir.around(mc.level, box, way.x, way.y, way.z)) continue;
				open++;
				require(moved, box + " by " + way + ": the game stops at " + game);
			}
			return new int[] {open, free, stopped};
		});
		LOGGER.info("[framesaver] collisions: {} moves in open air, of {} free and {} stopped", count[0], count[1], count[2]);
		require(count[0] > 100_000 && count[2] > 5_000, "Both open air and blocks were tried");
	}

	/** The same entities are drawn from every angle, also with glowing, leashed and marked ones. */
	private static void views(ClientGameTestContext context, FrameSaver module) {
		int[] count = context.computeOnClient(mc -> {
			float yaw = mc.player.getYRot(), pitch = mc.player.getXRot();
			int visible = 0, hidden = 0;
			for (int turn = 0; turn < 72; turn++) {
				look(mc, turn * 35f, (turn % 7 - 3) * 25f);
				mc.renderFrame(true);
				var frustum = mc.gameRenderer.mainCamera().getCullFrustum();
				var at = mc.gameRenderer.mainCamera().position();
				var dispatcher = mc.levelRenderer.entityRenderDispatcher();
				for (Entity entity : mc.level.entitiesForRendering()) {
					module.setEnabled(false);
					boolean game = dispatcher.shouldRender(entity, frustum, at.x, at.y, at.z, 0.4f);
					module.setEnabled(true);
					boolean ours = dispatcher.shouldRender(entity, frustum, at.x, at.y, at.z, 0.4f);
					require(ours == game, entity + " at turn " + turn + ": the game says " + game);
					if (game) visible++;
					else hidden++;
				}
			}
			look(mc, yaw, pitch);
			return new int[] {visible, hidden};
		});
		LOGGER.info("[framesaver] views: {} answers equal in view, {} out of it", count[0], count[1]);
		require(count[0] > 500 && count[1] > 500, "Entities were both in view and out of it");
	}

	private static void look(Minecraft mc, float yaw, float pitch) {
		mc.player.setYRot(yaw);
		mc.player.yRotO = yaw;
		mc.player.setXRot(pitch);
		mc.player.xRotO = pitch;
	}

	/** Mobs, smoke, a HUD, a turning camera and the 20 ticks a second that frame times alone would hide. */

	private static void require(boolean condition, String message) {
		if (!condition) throw new AssertionError("FrameSaver: " + message);
	}
}
