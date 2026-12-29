package unlucky.performance.settings;

import com.google.gson.JsonElement;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/** One value of a {@link Feature}. */
public abstract class Setting<T> {
	public final String name;
	public final String description;
	public final T initial;
	protected T value;
	private @Nullable Toggle parent;

	protected Setting(String name, String description, T initial) {
		this.name = name;
		this.description = description;
		this.initial = initial;
		value = initial;
	}

	public T get() {
		return value;
	}

	public void set(T value) {
		this.value = value;
	}

	/** Whether the setting changes anything as things are. */
	public boolean needed() {
		return parent == null || parent.get();
	}

	/** The toggle this one belongs to, if any. */
	public @Nullable Toggle parent() {
		return parent;
	}

	void belongsTo(Toggle parent) {
		this.parent = parent;
	}

	/** The name in the config file and in option ids. */
	public String key() {
		return key(name);
	}

	static String key(String name) {
		return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
	}

	abstract JsonElement write();

	/** Leaves the value alone when the file holds something else. */
	abstract void read(JsonElement json);
}
