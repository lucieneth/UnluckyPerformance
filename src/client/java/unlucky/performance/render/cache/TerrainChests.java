package unlucky.performance.render.cache;

import unlucky.performance.UnluckyPerformance;
import unlucky.performance.Features;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.platform.Transparency;
import com.mojang.blaze3d.vertex.PoseStack;

import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.slf4j.Logger;

import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.SingleVariant;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.renderer.blockentity.ShulkerBoxRenderer;
import net.minecraft.client.renderer.blockentity.state.ChestRenderState.ChestMaterialType;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CopperChestBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

import unlucky.performance.feature.GeometryCache;
import unlucky.performance.render.parallel.ParallelFrame;

/**
 * Closed chests and shulker boxes as part of the terrain.
 *
 * <p>The game draws every chest on its own, every frame, although its lid hardly ever moves. Here
 * the shape of the closed chest is turned into an ordinary block model once, and the section
 * workers put it into the section mesh. A chest whose lid moves is left to the game again: the
 * section is rebuilt when it starts and when it is closed.
 *
 * <p>The table is immutable and replaced as a whole on the client thread, so workers need no lock.
 */
public final class TerrainChests {
	private static final Logger LOGGER = UnluckyPerformance.LOGGER;
	private static final float EPSILON = 1e-4f;
	/** Directions of the two lights the game shines on block entities, see {@link #tint}. */
	private static final Vector3fc LIGHT = new Vector3f(0.2f, 1, -0.7f).normalize();
	private static final Vector3fc LIGHT_BACK = new Vector3f(-0.2f, 1, 0.7f).normalize();
	private static final Vector3fc LIGHT_NETHER = new Vector3f(-0.2f, -1, 0.7f).normalize();

	/** Null while nothing is baked. */
	private static volatile Map<BlockState, BlockStateModel> table;
	private static boolean lastWanted;

	private TerrainChests() {}

	/** At startup, before the game collects its block colours. */
	public static void registerTints() {
		List<BlockTintSource> sources = new ArrayList<>();
		sources.add(state -> -1);
		for (Direction direction : Direction.values()) {
			int plain = tint(direction, CardinalLighting.DEFAULT);
			int nether = tint(direction, CardinalLighting.NETHER);
			sources.add(new BlockTintSource() {
				@Override
				public int color(BlockState state) {
					return plain;
				}

				@Override
				public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
					return level.cardinalLighting() == CardinalLighting.NETHER ? nether : plain;
				}
			});
		}
		BlockColorRegistry.register(sources, blocks().toArray(Block[]::new));
	}

	private static List<Block> blocks() {
		List<Block> blocks = new ArrayList<>();
		for (Block block : BuiltInRegistries.BLOCK) {
			// Another mod's chest may have a renderer of its own.
			if ((block instanceof ChestBlock || block instanceof EnderChestBlock || block instanceof ShulkerBoxBlock)
					&& BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("minecraft")) blocks.add(block);
		}
		return blocks;
	}

	/**
	 * Terrain is shaded by a fixed number per side, block entities by two lights. Every quad asks for
	 * the shade of the top, and this grey turns that into what the two lights would give.
	 */
	private static int tint(Direction direction, CardinalLighting lighting) {
		Vector3fc normal = direction.getUnitVec3f();
		Vector3fc second = lighting == CardinalLighting.NETHER ? LIGHT_NETHER : LIGHT_BACK;
		float light = Math.min(1, 0.6f * (Math.max(0, LIGHT.dot(normal)) + Math.max(0, second.dot(normal))) + 0.4f);
		int grey = Math.round(255 * Math.min(1, light / lighting.byFace(Direction.UP)));
		return 0xff000000 | grey << 16 | grey << 8 | grey;
	}

	private static boolean wanted() {
		GeometryCache feature = Features.GEOMETRY_CACHE;
		return feature.isEnabled() && feature.terrain.get() && !ParallelFrame.shadersActive();
	}

	/** Once per frame: a changed switch rebuilds the terrain. */
	static void nextFrame() {
		if (wanted() == lastWanted) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null) mc.levelExtractor.allChanged();
	}

	/** Right before all sections are rebuilt, which also follows every resource reload. */
	public static void rebuild() {
		lastWanted = wanted();
		table = null;
		if (!lastWanted) return;
		try {
			table = build(Minecraft.getInstance());
		} catch (RuntimeException e) {
			LOGGER.error("Chests stay out of the terrain", e);
		}
	}

	public static boolean active() {
		return table != null;
	}

	/** Cheap first question for the workers. */
	public static boolean mayBake(BlockState state) {
		Map<BlockState, BlockStateModel> models = table;
		return models != null && models.containsKey(state);
	}

	/** The model to put into the terrain, or null when the game has to draw this block entity itself. */
	public static BlockStateModel modelFor(BlockState state, BlockEntity entity) {
		Map<BlockState, BlockStateModel> models = table;
		if (models == null || !(entity instanceof LidLookup lid) || lid.unlucky$moving()) return null;
		return models.get(state);
	}

	public static BlockStateModel modelAt(BlockGetter level, BlockPos pos, BlockState state) {
		return mayBake(state) ? modelFor(state, level.getBlockEntity(pos)) : null;
	}

	/** A chest has to move between the terrain and the game's own drawing. */
	static void changed(BlockPos pos) {
		if (table == null) return;
		HeldWorld.pause();
		Minecraft.getInstance().levelExtractor.setBlocksDirty(pos.getX(), pos.getY(), pos.getZ(),
				pos.getX(), pos.getY(), pos.getZ());
	}

	private static Map<BlockState, BlockStateModel> build(Minecraft mc) {
		ResourceManager resources = mc.getResourceManager();
		boolean chests = !customModels(resources, "chest");
		boolean shulkers = !customModels(resources, "shulker");
		boolean christmas = ChestRenderer.xmasTextures();
		Map<List<Object>, BlockStateModel> shapes = new java.util.HashMap<>();
		Map<BlockState, BlockStateModel> result = new IdentityHashMap<>();
		for (Block block : blocks()) {
			boolean shulker = block instanceof ShulkerBoxBlock;
			if (shulker ? !shulkers : !chests) continue;
			for (BlockState state : block.getStateDefinition().getPossibleStates()) {
				Direction facing = state.getValue(shulker ? ShulkerBoxBlock.FACING
						: block instanceof EnderChestBlock ? EnderChestBlock.FACING : ChestBlock.FACING);
				ChestType type = block instanceof ChestBlock ? state.getValue(ChestBlock.TYPE) : ChestType.SINGLE;
				BlockStateModel model = shapes.computeIfAbsent(List.of(block, facing, type),
						key -> shulker ? shulker(mc, state, (ShulkerBoxBlock) block, facing)
								: chest(mc, state, facing, type, christmas));
				if (model != null) result.put(state, model);
			}
		}
		return result.isEmpty() ? null : result;
	}

	/** Packs for OptiFine, EMF and ETF can replace the shape or the texture of single chests. */
	private static boolean customModels(ResourceManager resources, String name) {
		for (String folder : new String[] { "optifine", "emf", "etf", "textures/entity/" + name }) {
			for (Identifier file : resources.listResources(folder, id -> changesModel(id.getPath(), name)).keySet()) {
				LOGGER.info("{} models stay out of the terrain because of {}", name, file);
				return true;
			}
		}
		return false;
	}

	/** Chest screens, chestplates and connected blocks also have such names, but do not touch the chest in the world. */
	static boolean changesModel(String path, String name) {
		if (path.startsWith("textures/entity/")) return path.matches(".*(_e|\\d)\\.png|.*\\.properties");
		return path.contains(name) && !path.matches("[^/]+/(gui|cit|ctm)/.*");
	}

	private static BlockStateModel chest(Minecraft mc, BlockState state, Direction facing, ChestType type,
			boolean christmas) {
		SpriteId sprite = Sheets.chooseSprite(material(state.getBlock(), christmas), type);
		return bake(mc, state, mc.getEntityModels().bakeLayer(ChestRenderer.LAYERS.select(type)),
				ChestRenderer.modelTransformation(facing).getMatrix(), sprite, "entity/chest/", "unlucky-performance/chest/");
	}

	private static BlockStateModel shulker(Minecraft mc, BlockState state, ShulkerBoxBlock block, Direction facing) {
		SpriteId sprite = block.getColor() == null ? Sheets.DEFAULT_SHULKER_TEXTURE_LOCATION
				: Sheets.getShulkerBoxSprite(block.getColor());
		return bake(mc, state, mc.getEntityModels().bakeLayer(ModelLayers.SHULKER_BOX),
				ShulkerBoxRenderer.modelTransform(facing).getMatrix(), sprite, "entity/shulker/", "unlucky-performance/shulker/");
	}

	/** The choice of {@code ChestRenderer.getChestMaterial}. */
	private static ChestMaterialType material(Block block, boolean christmas) {
		if (block instanceof CopperChestBlock copper) {
			return switch (copper.getState()) {
				case UNAFFECTED -> ChestMaterialType.COPPER_UNAFFECTED;
				case EXPOSED -> ChestMaterialType.COPPER_EXPOSED;
				case WEATHERED -> ChestMaterialType.COPPER_WEATHERED;
				case OXIDIZED -> ChestMaterialType.COPPER_OXIDIZED;
			};
		}
		if (block instanceof EnderChestBlock) return ChestMaterialType.ENDER_CHEST;
		if (christmas) return ChestMaterialType.CHRISTMAS;
		return block == Blocks.TRAPPED_CHEST ? ChestMaterialType.TRAPPED : ChestMaterialType.REGULAR;
	}

	private record Side(Vector3f[] corners, float[] u, float[] v, Vector3f normal, int cube) {}

	private static BlockStateModel bake(Minecraft mc, BlockState state, ModelPart root, Matrix4fc transform,
			SpriteId original, String from, String to) {
		Identifier texture = original.texture();
		if (!texture.getPath().startsWith(from)) return null;
		TextureAtlasSprite sprite = mc.getAtlasManager().get(new SpriteId(TextureAtlas.LOCATION_BLOCKS,
				texture.withPath(to + texture.getPath().substring(from.length()))));
		if (sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation())) return null;

		List<Side> sides = new ArrayList<>();
		List<Vector3f[]> boxes = new ArrayList<>();
		PoseStack stack = new PoseStack();
		stack.mulPose(transform);
		root.visit(stack, (pose, path, index, cube) -> {
			Vector3f min = new Vector3f(Float.MAX_VALUE);
			Vector3f max = new Vector3f(-Float.MAX_VALUE);
			for (ModelPart.Polygon polygon : cube.polygons) {
				ModelPart.Vertex[] vertices = polygon.vertices();
				Vector3f[] corners = new Vector3f[4];
				float[] u = new float[4];
				float[] v = new float[4];
				for (int i = 0; i < 4; i++) {
					ModelPart.Vertex vertex = vertices[i];
					corners[i] = pose.pose().transformPosition(
							new Vector3f(vertex.worldX(), vertex.worldY(), vertex.worldZ()));
					u[i] = vertex.u();
					v[i] = vertex.v();
					min.min(corners[i]);
					max.max(corners[i]);
				}
				Vector3f normal = pose.pose().transformDirection(new Vector3f(polygon.normal())).normalize();
				sides.add(new Side(corners, u, v, normal, boxes.size()));
			}
			boxes.add(new Vector3f[] { min, max });
		});

		Direction partner = !state.hasProperty(ChestBlock.TYPE) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE
				? null : ChestBlock.getConnectedDirection(state);
		QuadCollection.Builder quads = new QuadCollection.Builder();
		for (Side side : sides) {
			if (hidden(side, boxes) || touchesOtherHalf(side, partner)) continue;
			quads.addUnculledFace(quad(side, sprite));
		}
		Material.Baked particle = mc.getModelManager().getBlockStateModelSet().get(state).particleMaterial();
		return new SingleVariant(new SimpleModelWrapper(quads.build(), false, particle));
	}

	/** Inside another box of the closed model: the underside of the lid and the open top. */
	private static boolean hidden(Side side, List<Vector3f[]> boxes) {
		for (int i = 0; i < boxes.size(); i++) {
			if (i == side.cube) continue;
			Vector3f min = boxes.get(i)[0];
			Vector3f max = boxes.get(i)[1];
			boolean inside = true;
			for (Vector3f corner : side.corners) {
				for (int axis = 0; axis < 3 && inside; axis++) {
					// Along the normal it has to be really inside, a shared outer face stays.
					float margin = Math.abs(side.normal.get(axis)) > 0.5f ? 0.01f : -EPSILON;
					inside = corner.get(axis) >= min.get(axis) + margin && corner.get(axis) <= max.get(axis) - margin;
				}
			}
			if (inside) return true;
		}
		return false;
	}

	/** The side where the two halves of a double chest meet. */
	private static boolean touchesOtherHalf(Side side, Direction partner) {
		if (partner == null || partner.getUnitVec3f().dot(side.normal) < 0.5f) return false;
		float at = side.corners[0].get(partner.getAxis().ordinal());
		return at < EPSILON || at > 1 - EPSILON;
	}

	private static BakedQuad quad(Side side, TextureAtlasSprite sprite) {
		Vector3f[] corners = side.corners;
		Vector3f winding = new Vector3f(corners[1]).sub(corners[0])
				.cross(new Vector3f(corners[2]).sub(corners[1]));
		boolean reverse = winding.dot(side.normal) < 0;
		Vector3f[] points = new Vector3f[4];
		long[] uv = new long[4];
		float minU = 1, minV = 1, maxU = 0, maxV = 0;
		for (int i = 0; i < 4; i++) {
			int from = reverse ? 3 - i : i;
			points[i] = corners[from];
			uv[i] = UVPair.pack(sprite.getU(side.u[from]), sprite.getV(side.v[from]));
			minU = Math.min(minU, side.u[from]);
			minV = Math.min(minV, side.v[from]);
			maxU = Math.max(maxU, side.u[from]);
			maxV = Math.max(maxV, side.v[from]);
		}
		Direction direction = Direction.getApproximateNearest(side.normal.x, side.normal.y, side.normal.z);
		// The game draws them with a cutout shader: a half transparent texture is not blended either.
		boolean opaque = sprite.contents().computeTransparency(minU, minV, maxU, maxV).isOpaque();
		return new BakedQuad(points[0], points[1], points[2], points[3], uv[0], uv[1], uv[2], uv[3], direction,
				BakedQuad.MaterialInfo.of(new Material.Baked(sprite, false),
						opaque ? Transparency.NONE : Transparency.TRANSPARENT, direction.ordinal() + 1, Direction.UP, 0));
	}
}
