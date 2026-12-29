package unlucky.performance.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

public final class Toggle extends Setting<Boolean> {
	public Toggle(String name, String description, boolean initial) {
		super(name, description, initial);
	}

	@Override
	JsonElement write() {
		return new JsonPrimitive(value);
	}

	@Override
	void read(JsonElement json) {
		if (json instanceof JsonPrimitive primitive && primitive.isBoolean()) set(primitive.getAsBoolean());
	}
}
