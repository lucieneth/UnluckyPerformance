package unlucky.performance.test;

import java.util.List;
import java.util.function.Function;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import org.jspecify.annotations.Nullable;
import unlucky.performance.Features;
import unlucky.performance.UnluckyPerformance;
import unlucky.performance.gui.PerformanceScreen;
import unlucky.performance.settings.Config;
import unlucky.performance.settings.Feature;

/** Goes through Options and Video Settings with the mouse, switches a feature on, and finds it in the config file. */
final class SettingsTest {
	private SettingsTest() {
	}

	static void run(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			require(UnluckyPerformance.ACTIVE, "The mod is active");
			for (Feature feature : Features.ALL) require(!feature.isEnabled(), feature.name + " is off to begin with");
			mc.gui.setScreen(new OptionsScreen(new TitleScreen(), mc.options));
		});
		context.waitTicks(5);
		context.clickScreenButton("options.video");
		context.waitTicks(5);
		context.takeScreenshot("settings_video");
		if (UnluckyPerformance.SODIUM) SodiumSettings.use(context);
		else vanilla(context);
		context.runOnClient(mc -> {
			require(Features.FAST_TERRAIN.isEnabled(), "The click switched FastTerrain on");
			mc.gui.setScreen(new TitleScreen());
		});
		context.waitTicks(5);
		context.runOnClient(mc -> {
			int threads = Features.MULTI_THREAD.threads.get();
			Features.MULTI_THREAD.threads.set(6);
			Config.save();
			Features.MULTI_THREAD.threads.set(2);
			Features.FAST_TERRAIN.setEnabled(false);
			Config.load();
			require(Features.MULTI_THREAD.threads.get() == 6 && Features.FAST_TERRAIN.isEnabled(), "The config file brings the settings back");
			Features.MULTI_THREAD.threads.set(threads);
			Features.FAST_TERRAIN.setEnabled(false);
			Config.save();
		});
	}

	private static void vanilla(ClientGameTestContext context) {
		click(context, "Unlucky Performance...");
		context.runOnClient(mc -> {
			require(mc.gui.screen() instanceof PerformanceScreen, "The button opens our screen");
			require(!find(mc, "Skip hidden terrain").active, "Settings of a feature that is off are grey");
			for (Feature feature : Features.ALL) require(find(mc, feature.name + ":") != null, feature.name + " has a switch");
		});
		context.takeScreenshot("settings_off");
		click(context, "Fast terrain:");
		context.runOnClient(mc -> {
			String text = find(mc, "Fast terrain:").getMessage().getString();
			require(text.contains("needs Sodium"), "It says what is missing: " + text);
			require(find(mc, "Skip hidden terrain").active, "Its settings can be changed now");
		});
		context.takeScreenshot("settings_on");
		for (int page = 1; page <= 4; page++) {
			context.getInput().scroll(-12);
			context.waitTicks(3);
			context.takeScreenshot("settings_page" + page);
		}
	}

	private static void click(ClientGameTestContext context, String text) {
		click(context, mc -> {
			AbstractWidget widget = find(mc, text);
			require(widget != null, "There is a button " + text);
			return widget.getRectangle();
		});
	}

	static void click(ClientGameTestContext context, Function<Minecraft, ScreenRectangle> place) {
		double[] at = context.computeOnClient(mc -> {
			ScreenRectangle area = place.apply(mc);
			Window window = mc.getWindow();
			return new double[] {(area.left() + area.width() / 2.0) * window.getScreenWidth() / window.getGuiScaledWidth(),
					(area.top() + area.height() / 2.0) * window.getScreenHeight() / window.getGuiScaledHeight()};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(3);
	}

	private static @Nullable AbstractWidget find(Minecraft mc, String text) {
		return find(mc.gui.screen().children(), text);
	}

	private static @Nullable AbstractWidget find(List<? extends GuiEventListener> children, String text) {
		for (GuiEventListener child : children) {
			if (child instanceof AbstractWidget widget && widget.getMessage().getString().startsWith(text)) return widget;
			AbstractWidget inside = child instanceof ContainerEventHandler container ? find(container.children(), text) : null;
			if (inside != null) return inside;
		}
		return null;
	}

	static void require(boolean condition, String message) {
		if (!condition) throw new AssertionError("Settings: " + message);
	}
}
