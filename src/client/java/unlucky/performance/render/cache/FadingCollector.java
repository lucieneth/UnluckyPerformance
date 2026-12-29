package unlucky.performance.render.cache;

import java.util.List;
import java.util.function.Function;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadAtlas;
import net.fabricmc.fabric.api.client.rendering.v1.SubmitRenderPhase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.client.renderer.gizmos.DrawableGizmoPrimitives;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.ARGB;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import unlucky.performance.mixin.RenderSetupAccessor;
import unlucky.performance.mixin.RenderTypeAccessor;
import unlucky.performance.mixin.TextureBindingAccessor;

/**
 * Passes on what an item frame draws, partly see-through.
 *
 * <p>The game's block and item submissions carry no transparency, so their quads go out as custom
 * geometry on the blending sheet of the same texture. Everything else only gets its colours changed.
 */
final class FadingCollector implements SubmitNodeCollector {
	private static final Direction[] SIDES = Direction.values();

	private final SubmitNodeCollector root;
	private final OrderedSubmitNodeCollector target;
	private final int alpha;

	FadingCollector(SubmitNodeCollector root, OrderedSubmitNodeCollector target, int alpha) {
		this.root = root;
		this.target = target;
		this.alpha = alpha;
	}

	private int fade(int color) {
		return (color >>> 24) * alpha / 255 << 24 | color & 0xFFFFFF;
	}

	@Override
	public OrderedSubmitNodeCollector order(int order) {
		return new FadingCollector(root, root.order(order), alpha);
	}

	// ---- the frame and the item ----

	@Override
	public void submitBlockModel(PoseStack pose, RenderType type, List<BlockStateModelPart> parts, int[] tints,
			int light, int overlay, int outline) {
		RenderType sheet = null;
		for (BlockStateModelPart part : parts) {
			for (int side = 0; side <= SIDES.length && sheet == null; side++) {
				List<BakedQuad> quads = part.getQuads(side == SIDES.length ? null : SIDES[side]);
				if (!quads.isEmpty()) sheet = sheet(quads.getFirst(), ItemStackRenderState.FoilType.NONE);
			}
		}
		if (sheet == null) return;
		target.submitCustomGeometry(pose, sheet, (at, buffer) -> {
			QuadInstance instance = instance(light, overlay);
			for (BlockStateModelPart part : parts) {
				for (Direction side : SIDES) put(at, buffer, part.getQuads(side), tints, instance);
				put(at, buffer, part.getQuads(null), tints, instance);
			}
		});
	}

	@Override
	public void submitItem(PoseStack pose, ItemDisplayContext context, int light, int overlay, int outline, int[] tints,
			ItemQuads quads, ItemStackRenderState.FoilType shimmer) {
		ItemStackRenderState.FoilType foil = shimmer(shimmer);
		List<BakedQuad> all = quads.all();
		// An item may mix both texture sheets; nearly all use one.
		for (int from = 0; from < all.size();) {
			RenderType sheet = sheet(all.get(from), foil);
			int to = from + 1;
			while (to < all.size() && sheet(all.get(to), foil) == sheet) to++;
			List<BakedQuad> run = from == 0 && to == all.size() ? all : all.subList(from, to);
			target.submitCustomGeometry(pose, sheet, (at, buffer) -> {
				QuadInstance instance = instance(light, overlay);
				if (foil != ItemStackRenderState.FoilType.SPECIAL) {
					put(at, buffer, run, tints, instance);
					return;
				}
				for (BakedQuad quad : run) {
					instance.setColor(fade(tint(quad, tints)));
					buffer.putBakedQuadWithGlint(at, quad, instance, at);
				}
			});
			from = to;
		}
	}

	/** The shimmer's shader never lets an item be more see-through than the shimmer is strong. */
	private ItemStackRenderState.FoilType shimmer(ItemStackRenderState.FoilType foil) {
		return alpha < 255 * Minecraft.getInstance().options.glintStrength().get() ? ItemStackRenderState.FoilType.NONE : foil;
	}

	private static RenderType sheet(BakedQuad quad, ItemStackRenderState.FoilType foil) {
		Identifier atlas = quad.materialInfo().sprite().atlasLocation();
		return switch (foil) {
			case NONE -> RenderTypes.itemTranslucent(atlas);
			case STANDARD -> RenderTypes.itemTranslucentGlint(atlas);
			case SPECIAL -> RenderTypes.itemTranslucentGlintSpecial(atlas);
		};
	}

	private static QuadInstance instance(int light, int overlay) {
		QuadInstance instance = new QuadInstance();
		instance.setLightCoords(light);
		instance.setOverlayCoords(overlay);
		return instance;
	}

	private void put(PoseStack.Pose pose, VertexConsumer buffer, List<BakedQuad> quads, int[] tints, QuadInstance instance) {
		for (int i = 0; i < quads.size(); i++) {
			BakedQuad quad = quads.get(i);
			instance.setColor(fade(tint(quad, tints)));
			buffer.putBakedQuad(pose, quad, instance);
		}
	}

	/** Fabric's form of a model, which is also how it submits the game's own frames. */
	private void submitMesh(PoseStack pose, Mesh mesh, int[] tints, int light, int overlay, ItemStackRenderState.FoilType shimmer) {
		boolean[] used = new boolean[QuadAtlas.values().length];
		mesh.forEach(quad -> used[quad.atlas().ordinal()] = true);
		for (QuadAtlas atlas : QuadAtlas.values()) {
			if (!used[atlas.ordinal()]) continue;
			// The special shimmer needs texture positions a mesh doesn't have.
			RenderType sheet = shimmer == ItemStackRenderState.FoilType.NONE ? RenderTypes.itemTranslucent(atlas.getTextureLocation())
					: RenderTypes.itemTranslucentGlint(atlas.getTextureLocation());
			target.submitCustomGeometry(pose, sheet, (at, buffer) -> {
				Vector3f point = new Vector3f(), normal = new Vector3f();
				mesh.forEach(quad -> {
					if (quad.atlas() != atlas) return;
					int tint = tint(quad.tintIndex(), tints);
					for (int i = 0; i < 4; i++) {
						at.pose().transformPosition(quad.copyPos(i, point));
						if (quad.hasNormal(i)) quad.copyNormal(i, normal);
						else normal.set(quad.faceNormal());
						at.transformNormal(normal, normal);
						int lit = quad.emissive() ? LightCoordsUtil.FULL_BRIGHT : LightCoordsUtil.max(light, quad.lightmap(i));
						buffer.addVertex(point.x, point.y, point.z, fade(ARGB.multiply(quad.color(i), tint)),
								quad.u(i), quad.v(i), overlay, lit, normal.x, normal.y, normal.z);
					}
				});
			});
		}
	}

	private static int tint(BakedQuad quad, int[] tints) {
		return tint(quad.materialInfo().tintIndex(), tints);
	}

	private static int tint(int index, int[] tints) {
		return index >= 0 && index < tints.length ? tints[index] : -1;
	}

	/** Heads, shields, banners and other items with a model of their own. */
	@Override
	public <S> void submitModel(Model<? super S> model, S state, PoseStack pose, RenderType type, int light, int overlay,
			int color, @Nullable UvMapping uv, int outline) {
		Identifier texture = type.hasBlending() ? null : texture(type);
		target.submitModel(model, state, pose, texture == null ? type : RenderTypes.entityTranslucentCull(texture),
				light, overlay, fade(color), uv, outline);
	}

	// ---- maps ----

	@Override
	public void submitCustomGeometry(PoseStack pose, RenderType type, CustomGeometryRenderer geometry) {
		target.submitCustomGeometry(pose, type, (at, buffer) -> geometry.render(at, new Fading(buffer, alpha)));
	}

	@Override
	public void submitText(PoseStack pose, float x, float y, FormattedCharSequence text, boolean shadow,
			Font.DisplayMode mode, int light, int color, int background, int outline) {
		target.submitText(pose, x, y, text, shadow, mode, light, fade(color), fade(background), fade(outline));
	}

	@Override
	public void submitTextBackground(PoseStack pose, float x0, float y0, float x1, float y1, int color,
			Font.DisplayMode mode, int light) {
		target.submitTextBackground(pose, x0, y0, x1, y1, fade(color), mode, light);
	}

	/** Changes the alpha of every colour on the way. */
	private record Fading(VertexConsumer to, int alpha) implements VertexConsumer {
		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			to.addVertex(x, y, z);
			return this;
		}

		@Override
		public VertexConsumer setColor(int r, int g, int b, int a) {
			to.setColor(r, g, b, a * alpha / 255);
			return this;
		}

		@Override
		public VertexConsumer setColor(int color) {
			to.setColor((color >>> 24) * alpha / 255 << 24 | color & 0xFFFFFF);
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			to.setUv(u, v);
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			to.setUv1(u, v);
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			to.setUv2(u, v);
			return this;
		}

		@Override
		public VertexConsumer setUv3(float u, float v) {
			to.setUv3(u, v);
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			to.setNormal(x, y, z);
			return this;
		}

		@Override
		public VertexConsumer setLineWidth(float width) {
			to.setLineWidth(width);
			return this;
		}
	}

	// ---- unchanged: names over the frame, and what frames never draw ----

	@Override
	public void submitNameTag(PoseStack pose, @Nullable Vec3 at, int offset, Component name, boolean seeThrough,
			int light, CameraRenderState camera) {
		target.submitNameTag(pose, at, offset, name, seeThrough, light, camera);
	}

	@Override
	public void submitShadow(PoseStack pose, float radius, List<EntityRenderState.ShadowPiece> pieces) {
		target.submitShadow(pose, radius, pieces);
	}

	@Override
	public void submitFlame(PoseStack pose, EntityRenderState state, Quaternionf rotation) {
		target.submitFlame(pose, state, rotation);
	}

	@Override
	public void submitLeash(PoseStack pose, EntityRenderState.LeashState state) {
		target.submitLeash(pose, state);
	}

	@Override
	public <S> void submitCrumblingOverlay(Model<? super S> model, S state, PoseStack pose, RenderType type, int light,
			int overlay, int color, ModelFeatureRenderer.CrumblingOverlay crumbling) {
		target.submitCrumblingOverlay(model, state, pose, type, light, overlay, color, crumbling);
	}

	@Override
	public void submitMovingBlock(PoseStack pose, MovingBlockRenderState state, int outline) {
		target.submitMovingBlock(pose, state, outline);
	}

	@Override
	public void submitBreakingBlockModel(PoseStack pose, List<BlockStateModelPart> parts, int progress, boolean translucent) {
		target.submitBreakingBlockModel(pose, parts, progress, translucent);
	}

	@Override
	public void submitShapeOutline(PoseStack pose, VoxelShape shape, RenderType type, int color, float width, boolean afterTerrain) {
		target.submitShapeOutline(pose, shape, type, color, width, afterTerrain);
	}

	@Override
	public void submitQuadParticleGroup(QuadParticleRenderState particles) {
		target.submitQuadParticleGroup(particles);
	}

	@Override
	public void submitGizmoPrimitives(DrawableGizmoPrimitives.Group group, CameraRenderState camera, boolean onTop) {
		target.submitGizmoPrimitives(group, camera, onTop);
	}

	// ---- Fabric's versions, which carry a mesh next to the game's quads ----

	@Override
	public void submitBlockModel(PoseStack pose, Function<ChunkSectionLayer, RenderType> types, boolean translucent,
			List<BlockStateModelPart> parts, Mesh mesh, int[] tints, int light, int overlay, int outline) {
		submitBlockModel(pose, types.apply(ChunkSectionLayer.SOLID), parts, tints, light, overlay, outline);
		if (mesh != null) submitMesh(pose, mesh, tints, light, overlay, ItemStackRenderState.FoilType.NONE);
	}

	@Override
	public void submitBreakingBlockModel(PoseStack pose, List<BlockStateModelPart> parts, Mesh mesh, int progress, boolean translucent) {
		target.submitBreakingBlockModel(pose, parts, mesh, progress, translucent);
	}

	@Override
	public void submitItem(PoseStack pose, ItemDisplayContext context, int light, int overlay, int outline, int[] tints,
			ItemQuads quads, Mesh mesh, ItemStackRenderState.FoilType foil) {
		submitItem(pose, context, light, overlay, outline, tints, quads, foil);
		if (mesh != null) submitMesh(pose, mesh, tints, light, overlay, shimmer(foil));
	}

	@Override
	public <T extends SubmitNode> void submitCustom(SubmitRenderPhase<T> phase, T node) {
		target.submitCustom(phase, node);
	}

	/** The texture a material draws with, or null when it is not a plain one. */
	private static Identifier texture(RenderType type) {
		Object binding = ((RenderSetupAccessor) (Object) ((RenderTypeAccessor) type).unlucky$state())
				.unlucky$textures().get("Sampler0");
		return binding instanceof TextureBindingAccessor texture ? texture.unlucky$location() : null;
	}
}
