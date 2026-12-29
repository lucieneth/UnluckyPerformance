package unlucky.performance.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

/** A whole number within limits. */
public final class Amount extends Setting<Integer> {
	public final int min;
	public final int max;
	public final int step;

	public Amount(String name, String description, int initial, int min, int max, int step) {
		super(name, description, initial);
		this.min = min;
		this.max = max;
		this.step = step;
	}

	@Override
	public void set(Integer value) {
		super.set(at(stepOf(value)));
	}

	/** How many steps there are above the lowest value. */
	public int steps() {
		return (max - min) / step;
	}

	public int stepOf(int value) {
		return Math.min(steps(), Math.round((Math.clamp(value, min, max) - min) / (float) step));
	}

	public int at(int steps) {
		return min + steps * step;
	}

	@Override
	JsonElement write() {
		return new JsonPrimitive(value);
	}

	@Override
	void read(JsonElement json) {
		if (json instanceof JsonPrimitive primitive && primitive.isNumber()) set(primitive.getAsInt());
	}
}
