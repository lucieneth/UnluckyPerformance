package unlucky.performance.gui;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.FrameLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import unlucky.performance.benchmark.Benchmark;
import unlucky.performance.benchmark.Plan;
import unlucky.performance.benchmark.Report;

/** What to do before the benchmark, and its start. */
public final class BenchmarkScreen extends Screen {
	public static final Component TITLE = Component.literal("Benchmark");
	private static final int WIDTH = 340, BUTTON = 110;

	private final Screen lastScreen;
	private final @Nullable String news;
	private LinearLayout layout = LinearLayout.vertical();

	/** {@code news} is what happened to the last run, if there is something to say. */
	public BenchmarkScreen(Screen lastScreen, @Nullable String news) {
		super(TITLE);
		this.lastScreen = lastScreen;
		this.news = news;
	}

	@Override
	protected void init() {
		boolean restart = Benchmark.needsRestart(), inWorld = minecraft.level != null;
		layout = LinearLayout.vertical().spacing(8);
		layout.defaultCellSetting().alignHorizontallyCenter();
		layout.addChild(new StringWidget(title.copy().withStyle(ChatFormatting.BOLD), font));
		if (news != null) text(Component.literal(news).withStyle(ChatFormatting.YELLOW));
		text(Component.literal("Measures your FPS without and with Unlucky Performance. It makes its own world and uses its own video "
				+ "settings, the same for everybody. Your settings come back at the end and the world is deleted."));
		text(Component.literal("""
				1. Close everything else: browser, Discord, launchers, videos, recording and overlays.
				2. On a laptop, plug in the charger.
				3. Start, then leave the mouse and keyboard alone for about 10 minutes. Esc stops it."""));
		if (inWorld) {
			text(Component.literal("Leave your world first.").withStyle(ChatFormatting.YELLOW));
		} else if (restart) {
			text(Component.literal("The game has to restart first. Press the button, then start the game again yourself. "
					+ "This page opens by itself.").withStyle(ChatFormatting.YELLOW));
		}

		LinearLayout buttons = LinearLayout.horizontal().spacing(4);
		Button start = restart
				? Button.builder(Component.literal("Close the game"), button -> {
					Benchmark.prepare();
					minecraft.stop();
				}).width(BUTTON).build()
				: Button.builder(Component.literal("Start"), button -> Benchmark.start(Plan.STANDARD)).width(BUTTON).build();
		start.active = !inWorld;
		buttons.addChild(start);
		Report last = Benchmark.lastReport();
		if (last != null) {
			buttons.addChild(Button.builder(Component.literal("Last result"),
					button -> minecraft.gui.setScreen(new BenchmarkResultScreen(this, last))).width(BUTTON).build());
		}
		buttons.addChild(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose()).width(BUTTON).build());
		layout.addChild(buttons);
		layout.visitWidgets(this::addRenderableWidget);
		repositionElements();
	}

	private void text(Component text) {
		layout.addChild(new MultiLineTextWidget(text, font).setMaxWidth(Math.min(WIDTH, width - 20)));
	}

	@Override
	protected void repositionElements() {
		layout.arrangeElements();
		FrameLayout.centerInRectangle(layout, getRectangle());
	}

	@Override
	public void onClose() {
		Benchmark.forget();
		minecraft.gui.setScreen(lastScreen);
	}
}
