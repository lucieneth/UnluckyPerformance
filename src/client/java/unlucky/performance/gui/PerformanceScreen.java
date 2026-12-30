package unlucky.performance.gui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import unlucky.performance.Features;
import unlucky.performance.settings.Amount;
import unlucky.performance.settings.Config;
import unlucky.performance.settings.Feature;
import unlucky.performance.settings.Setting;
import unlucky.performance.settings.Toggle;

/** All settings, opened from Video Settings. Sodium has its own Video Settings, see {@link SodiumPage}. */
public final class PerformanceScreen extends OptionsSubScreen {
	public static final Component TITLE = Component.literal("Unlucky Performance");

	/** A widget and what it changes. */
	private record Row(AbstractWidget widget, Feature feature, @Nullable Setting<?> setting) {
	}

	private final List<Row> rows = new ArrayList<>();

	public PerformanceScreen(Screen lastScreen, Options options) {
		super(lastScreen, options, TITLE);
	}

	@Override
	protected void addOptions() {
		rows.clear();
		list.addBig(Button.builder(Component.literal("Run benchmark..."),
				button -> minecraft.gui.setScreen(new BenchmarkScreen(this, null))).width(Button.BIG_WIDTH).build());
		for (Feature feature : Features.ALL) {
			list.addHeader(Component.literal(feature.name).withStyle(ChatFormatting.UNDERLINE, ChatFormatting.BOLD));
			OptionInstance<Boolean> main = OptionInstance.createBoolean(feature.name,
					OptionInstance.cachedConstantTooltip(Component.literal(feature.description)),
					(caption, on) -> state(feature, on), feature.isEnabled(), feature::setEnabled);
			list.addBig(main);
			rows.add(new Row(list.findOption(main), feature, null));

			List<AbstractWidget> widgets = new ArrayList<>();
			for (Setting<?> setting : feature.settings()) {
				AbstractWidget widget = option(setting).createButton(options);
				widgets.add(widget);
				rows.add(new Row(widget, feature, setting));
			}
			list.addSmall(widgets);
		}
		refresh();
	}

	private static OptionInstance<?> option(Setting<?> setting) {
		Component description = Component.literal(setting.description);
		return switch (setting) {
			case Toggle toggle -> OptionInstance.createBoolean(toggle.name, OptionInstance.cachedConstantTooltip(description),
					toggle.get(), toggle::set);
			// The slider counts steps, not values.
			case Amount amount -> new OptionInstance<>(amount.name, OptionInstance.cachedConstantTooltip(description),
					(caption, step) -> Options.genericValueLabel(caption, Component.literal(Integer.toString(amount.at(step)))),
					new OptionInstance.IntRange(0, amount.steps()), amount.stepOf(amount.get()),
					step -> amount.set(amount.at(step)));
			default -> throw new IllegalArgumentException(setting.name);
		};
	}

	/** "ON", or "ON (resting)" and the like when it is switched on but does nothing. */
	static Component state(Feature feature, boolean on) {
		String idle = on ? feature.idleReason() : null;
		Component state = on ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF;
		return idle == null ? state : Component.empty().append(state).append(" (" + idle + ")");
	}

	@Override
	public void tick() {
		super.tick();
		refresh();
	}

	private void refresh() {
		for (Row row : rows) {
			if (row.setting == null) {
				row.widget.setMessage(CommonComponents.optionNameValue(Component.literal(row.feature.name),
						state(row.feature, row.feature.isEnabled())));
			} else {
				row.widget.active = row.feature.isEnabled() && row.setting.needed();
			}
		}
	}

	@Override
	public void removed() {
		super.removed();
		Config.save();
	}

	public static void open(Screen parent) {
		Minecraft mc = Minecraft.getInstance();
		mc.gui.setScreen(new PerformanceScreen(parent, mc.options));
	}
}
