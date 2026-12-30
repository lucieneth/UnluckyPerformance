package unlucky.performance.gui;

import java.util.function.Function;
import net.caffeinemc.mods.sodium.api.config.ConfigEntryPoint;
import net.caffeinemc.mods.sodium.api.config.ConfigState;
import net.caffeinemc.mods.sodium.api.config.structure.ConfigBuilder;
import net.caffeinemc.mods.sodium.api.config.structure.OptionBuilder;
import net.caffeinemc.mods.sodium.api.config.structure.OptionGroupBuilder;
import net.caffeinemc.mods.sodium.api.config.structure.OptionPageBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import unlucky.performance.Features;
import unlucky.performance.UnluckyPerformance;
import unlucky.performance.settings.Amount;
import unlucky.performance.settings.Config;
import unlucky.performance.settings.Feature;
import unlucky.performance.settings.Setting;
import unlucky.performance.settings.Toggle;

/** The settings in Sodium's Video Settings. Only Sodium loads this class. */
public final class SodiumPage implements ConfigEntryPoint {
	@Override
	public void registerConfigLate(ConfigBuilder builder) {
		if (!UnluckyPerformance.ACTIVE) return;
		builder.registerOwnModOptions()
				.addPage(page(builder, "World and frames", Features.FAST_TERRAIN, Features.FRAME_SAVER, Features.WHOLE_FRAMES)
						.addOptionGroup(benchmark(builder)))
				.addPage(page(builder, "Mobs and blocks", Features.GEOMETRY_CACHE, Features.MULTI_THREAD, Features.ITEM_FRAMES))
				.addPage(page(builder, "Limits", Features.AUTO_DRAW_DISTANCE, Features.FOCUS_FPS));
	}

	private static OptionGroupBuilder benchmark(ConfigBuilder builder) {
		return builder.createOptionGroup().setName(BenchmarkScreen.TITLE)
				.addOption(builder.createExternalButtonOption(id("benchmark")).setName(Component.literal("Run benchmark..."))
						.setTooltip(Component.literal("Measures your FPS without and with this mod, in the same world for everybody"))
						.setEnabled(true)
						.setScreenConsumer(screen -> Minecraft.getInstance().gui.setScreen(new BenchmarkScreen(screen, null))));
	}

	private static OptionPageBuilder page(ConfigBuilder builder, String name, Feature... features) {
		OptionPageBuilder page = builder.createOptionPage().setName(Component.literal(name));
		for (Feature feature : features) page.addOptionGroup(group(builder, feature));
		return page;
	}

	private static OptionGroupBuilder group(ConfigBuilder builder, Feature feature) {
		Identifier main = id(feature.key());
		OptionGroupBuilder group = builder.createOptionGroup().setName(Component.literal(feature.name));
		group.addOption(builder.createBooleanOption(main)
				.setName(Component.literal(feature.name))
				.setTooltip(on -> description(feature))
				.setStorageHandler(Config::save)
				.setDefaultValue(false)
				.setBinding(feature::setEnabled, feature::isEnabled));
		for (Setting<?> setting : feature.settings()) group.addOption(option(builder, feature, main, setting));
		return group;
	}

	private static OptionBuilder option(ConfigBuilder builder, Feature feature, Identifier main, Setting<?> setting) {
		Identifier id = id(feature.key() + "/" + setting.key());
		Identifier parent = setting.parent() == null ? main : id(feature.key() + "/" + setting.parent().key());
		// Asks for what is chosen on the page, which is not applied yet.
		Function<ConfigState, Boolean> needed =
				state -> state.readBooleanOption(main) && state.readBooleanOption(parent);
		Identifier[] depends = parent == main ? new Identifier[] {main} : new Identifier[] {main, parent};
		return switch (setting) {
			case Toggle toggle -> builder.createBooleanOption(id)
					.setName(Component.literal(toggle.name))
					.setTooltip(Component.literal(toggle.description))
					.setStorageHandler(Config::save)
					.setDefaultValue(toggle.initial)
					.setBinding(toggle::set, toggle::get)
					.setEnabledProvider(needed, depends);
			case Amount amount -> builder.createIntegerOption(id)
					.setName(Component.literal(amount.name))
					.setTooltip(Component.literal(amount.description))
					.setStorageHandler(Config::save)
					.setDefaultValue(amount.initial)
					.setRange(amount.min, amount.max, amount.step)
					.setValueFormatter(value -> Component.literal(Integer.toString(value)))
					.setBinding(amount::set, amount::get)
					.setEnabledProvider(needed, depends);
			default -> throw new IllegalArgumentException(setting.name);
		};
	}

	private static Component description(Feature feature) {
		String idle = feature.isEnabled() ? feature.idleReason() : null;
		return Component.literal(idle == null ? feature.description : feature.description + "\n\nRight now: " + idle);
	}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(UnluckyPerformance.ID, path);
	}
}
