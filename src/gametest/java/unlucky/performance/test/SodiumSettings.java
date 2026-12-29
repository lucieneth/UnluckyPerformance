package unlucky.performance.test;

import java.util.List;

import net.caffeinemc.mods.sodium.client.config.ConfigManager;
import net.caffeinemc.mods.sodium.client.config.structure.ModOptions;
import net.caffeinemc.mods.sodium.client.gui.VideoSettingsScreen;
import net.caffeinemc.mods.sodium.client.gui.options.control.ControlElement;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import org.jspecify.annotations.Nullable;
import unlucky.performance.Features;
import unlucky.performance.UnluckyPerformance;

/** The same in Sodium's Video Settings, where changes wait for Apply. */
final class SodiumSettings {
	private SodiumSettings() {
	}

	static void use(ClientGameTestContext context) {
		int pages = context.computeOnClient(mc -> {
			SettingsTest.require(mc.gui.screen() instanceof VideoSettingsScreen, "Sodium's settings are open");
			return ours().pages().size();
		});
		SettingsTest.require(pages == 3, "Our pages: " + pages);
		for (int page = pages - 1; page >= 0; page--) {
			int index = page;
			context.runOnClient(mc -> ((VideoSettingsScreen) mc.gui.screen()).jumpToPage(ours().pages().get(index)));
			context.waitTicks(5);
			context.takeScreenshot("settings_sodium" + (page + 1));
		}
		SettingsTest.click(context, mc -> {
			ControlElement element = find(mc.gui.screen().children());
			SettingsTest.require(element != null, "FastTerrain has a switch");
			return element.getRectangle();
		});
		context.takeScreenshot("settings_sodium_on");
		context.runOnClient(mc -> {
			SettingsTest.require(!Features.FAST_TERRAIN.isEnabled(), "Nothing changes before Apply");
			ConfigManager.CONFIG.applyAllOptions();
		});
		context.waitTicks(3);
	}

	private static ModOptions ours() {
		return ConfigManager.CONFIG.getModOptions().stream().filter(mod -> mod.configId().equals(UnluckyPerformance.ID)).findFirst()
				.orElseThrow(() -> new AssertionError("Settings: Sodium does not know this mod"));
	}

	private static @Nullable ControlElement find(List<? extends GuiEventListener> children) {
		for (GuiEventListener child : children) {
			if (child instanceof ControlElement element && element.getOption().getName().getString().equals("Fast terrain")) return element;
			ControlElement inside = child instanceof ContainerEventHandler container ? find(container.children()) : null;
			if (inside != null) return inside;
		}
		return null;
	}
}
