package unlucky.performance.settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import unlucky.performance.util.SpeedTrial;

/** Something that can be switched on, with its settings. Everything is off until somebody asks for it. */
public abstract class Feature {
	public final String name;
	public final String description;
	private final List<Setting<?>> settings = new ArrayList<>();
	private boolean enabled;

	protected Feature(String name, String description) {
		this.name = name;
		this.description = description;
	}

	protected <S extends Setting<?>> S add(S setting) {
		settings.add(setting);
		return setting;
	}

	protected <S extends Setting<?>> S add(S setting, Toggle parent) {
		setting.belongsTo(parent);
		return add(setting);
	}

	public List<Setting<?>> settings() {
		return Collections.unmodifiableList(settings);
	}

	public String key() {
		return Setting.key(name);
	}

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		if (this.enabled == enabled) return;
		this.enabled = enabled;
		if (enabled) onEnable();
		else onDisable();
	}

	protected void onEnable() {
	}

	protected void onDisable() {
	}

	/** Once per client tick while switched on. */
	public void onTick() {
	}

	/** Why it is doing nothing although it is switched on, or null. */
	public @Nullable String idleReason() {
		return null;
	}

	/** {@link #idleReason()} for features that measure themselves. */
	protected static @Nullable String resting(SpeedTrial trial) {
		return trial.resting() ? "resting" : null;
	}

	protected static Minecraft mc() {
		return Minecraft.getInstance();
	}
}
