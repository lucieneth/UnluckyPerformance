package unlucky.performance.gui;

import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.FrameLayout;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutSettings;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import unlucky.performance.benchmark.Report;

/** The numbers of a benchmark, for one kind of view at a time. */
public final class BenchmarkResultScreen extends Screen {
	private static final int WIDTH = 340, BUTTON = 110;

	private final Screen lastScreen;
	private final Report report;
	private boolean turning;
	private LinearLayout layout = LinearLayout.vertical();

	public BenchmarkResultScreen(Screen lastScreen, Report report) {
		super(Component.literal("Benchmark result"));
		this.lastScreen = lastScreen;
		this.report = report;
	}

	@Override
	protected void init() {
		Report.Mode best = report.best();
		layout = LinearLayout.vertical().spacing(8);
		layout.defaultCellSetting().alignHorizontallyCenter();
		layout.addChild(new StringWidget(title.copy().withStyle(ChatFormatting.BOLD), font));
		layout.addChild(new StringWidget(Component.literal("Unlucky Performance: ")
				.append(gain(report.overall(Report.Mode.WITHOUT, turning, false), report.overall(best, turning, false)))
				.append(turning ? " FPS looking around" : " FPS standing still"), font));

		GridLayout table = new GridLayout().columnSpacing(16).rowSpacing(3);
		LayoutSettings right = table.newCellSettings().alignHorizontallyRight();
		row(table, right, 0, Component.literal("FPS (slowest 1%)"), Component.literal("Mod off"), Component.literal("Mod on"),
				Component.literal("Gain"), ChatFormatting.GRAY);
		int line = 1;
		for (String scene : report.scenes()) {
			Report.Speed from = report.speed(Report.Mode.WITHOUT, scene), to = report.speed(best, scene);
			if (from == null || to == null) continue;
			row(table, right, line++, Component.literal(scene), fps(from.average(turning), from.slowest(turning)),
					fps(to.average(turning), to.slowest(turning)), gain(from.average(turning), to.average(turning)), ChatFormatting.WHITE);
		}
		layout.addChild(table);

		StringBuilder computer = new StringBuilder();
		report.computer().forEach((name, value) -> computer.append(computer.isEmpty() ? "" : "\n").append(name).append(": ").append(value));
		text(Component.literal(computer.toString()).withStyle(ChatFormatting.GRAY));
		List<String> notes = report.notes();
		if (!notes.isEmpty()) text(Component.literal(String.join("\n", notes)).withStyle(ChatFormatting.YELLOW));

		LinearLayout buttons = LinearLayout.horizontal().spacing(4);
		buttons.addChild(Button.builder(Component.literal(turning ? "Standing still" : "Looking around"), button -> {
			turning = !turning;
			rebuildWidgets();
		}).width(BUTTON).build());
		buttons.addChild(Button.builder(Component.literal("Copy result"), button -> {
			minecraft.keyboardHandler.setClipboard(report.text());
			button.setMessage(Component.literal("Copied"));
		}).width(BUTTON).build());
		buttons.addChild(Button.builder(CommonComponents.GUI_DONE, button -> onClose()).width(BUTTON).build());
		layout.addChild(buttons);
		layout.visitWidgets(this::addRenderableWidget);
		repositionElements();
	}

	private void row(GridLayout table, LayoutSettings right, int row, MutableComponent name, MutableComponent from, MutableComponent to,
			MutableComponent gain, ChatFormatting color) {
		table.addChild(new StringWidget(name.withStyle(color), font), row, 0);
		table.addChild(new StringWidget(from.withStyle(color), font), row, 1, right);
		table.addChild(new StringWidget(to.withStyle(color), font), row, 2, right);
		table.addChild(new StringWidget(gain, font), row, 3, right);
	}

	private static MutableComponent fps(double average, double slowest) {
		return Component.literal(String.format(Locale.ROOT, "%.0f (%.0f)", average, slowest));
	}

	private static MutableComponent gain(double from, double to) {
		return Component.literal(Report.gain(from, to)).withStyle(to >= from ? ChatFormatting.GREEN : ChatFormatting.RED);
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
		minecraft.gui.setScreen(lastScreen);
	}
}
