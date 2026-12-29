package unlucky.performance.hud;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

/**
 * The stored HUD on the screen. Blending a window-sized picture costs the graphics card the same whether it is
 * full or empty, so only the parts that something was drawn on are put there.
 */
final class HudPicture {
	/** In GUI units, so the edges always lie between pixels. */
	private static final int CELL = 8;
	/** Shadows, outlines and slanted letters may reach a little past what they claim to cover. */
	private static final int MARGIN = 3;
	private static final Matrix3x2fc NO_POSE = new Matrix3x2f();

	record Area(int left, int top, int right, int bottom) {}

	private List<Area> areas = List.of();

	/** Notes where everything in {@code state} is going to be drawn. */
	void cover(GuiRenderState state, int width, int height) {
		List<ScreenRectangle> drawn = new ArrayList<>();
		state.forEachElement(element -> drawn.add(element.bounds()), GuiRenderState.TraverseRange.ALL);
		state.forEachItem(item -> drawn.add(item.bounds()));
		state.forEachText(text -> drawn.add(text.bounds()));
		state.forEachPictureInPicture(picture -> drawn.add(picture.bounds()));
		areas = areas(drawn, width, height);
	}

	int pixels(int scale) {
		int sum = 0;
		for (Area area : areas) sum += (area.right - area.left) * (area.bottom - area.top) * scale * scale;
		return sum;
	}

	/** Non-overlapping rectangles that cover everything in {@code drawn}, inside a GUI of the given size. */
	static List<Area> areas(List<ScreenRectangle> drawn, int width, int height) {
		int columns = (width + CELL - 1) / CELL, rows = (height + CELL - 1) / CELL;
		boolean[] used = new boolean[columns * rows];
		for (ScreenRectangle bounds : drawn) {
			if (bounds == null) continue;
			int left = Math.max(0, Math.floorDiv(bounds.left() - MARGIN, CELL));
			int top = Math.max(0, Math.floorDiv(bounds.top() - MARGIN, CELL));
			int right = Math.min(columns - 1, Math.floorDiv(bounds.right() + MARGIN, CELL));
			int bottom = Math.min(rows - 1, Math.floorDiv(bounds.bottom() + MARGIN, CELL));
			for (int y = top; y <= bottom; y++) {
				for (int x = left; x <= right; x++) used[y * columns + x] = true;
			}
		}
		List<Area> areas = new ArrayList<>();
		for (int y = 0; y < rows; y++) {
			for (int x = 0; x < columns; x++) {
				if (!used[y * columns + x]) continue;
				int right = x;
				while (right < columns && used[y * columns + right]) right++;
				int bottom = y;
				while (bottom < rows && full(used, columns, x, right, bottom)) {
					for (int i = x; i < right; i++) used[bottom * columns + i] = false;
					bottom++;
				}
				areas.add(new Area(x * CELL, y * CELL, Math.min(right * CELL, width), Math.min(bottom * CELL, height)));
				x = right - 1;
			}
		}
		return areas;
	}

	private static boolean full(boolean[] used, int columns, int left, int right, int row) {
		for (int x = left; x < right; x++) {
			if (!used[row * columns + x]) return false;
		}
		return true;
	}

	/**
	 * This frame's place for the picture. The areas are looked up when the game builds its GUI, which is after a
	 * new picture was recorded.
	 *
	 * @param u how much of the texture's width one GUI unit is, and {@code v} the same for its height
	 */
	record Element(HudPicture picture, TextureSetup textureSetup, float u, float v, ScreenRectangle bounds) implements GuiElementRenderState {
		@Override
		public void buildVertices(VertexConsumer consumer) {
			List<Area> areas = picture.areas;
			// Without a single corner the game would have an empty draw on its hands.
			if (areas.isEmpty()) quad(consumer, new Area(0, 0, 0, 0));
			for (Area area : areas) quad(consumer, area);
		}

		private void quad(VertexConsumer consumer, Area area) {
			corner(consumer, area.left, area.top);
			corner(consumer, area.left, area.bottom);
			corner(consumer, area.right, area.bottom);
			corner(consumer, area.right, area.top);
		}

		private void corner(VertexConsumer consumer, int x, int y) {
			consumer.addVertexWith2DPose(NO_POSE, x, y).setUv(x * u, 1.0f - y * v).setColor(-1);
		}

		@Override
		public GuiPipeline pipeline() {
			return GuiPipeline.TEXTURED_PREMULTIPLIED_ALPHA;
		}

		@Override
		public ScreenRectangle scissorArea() {
			return null;
		}
	}
}
