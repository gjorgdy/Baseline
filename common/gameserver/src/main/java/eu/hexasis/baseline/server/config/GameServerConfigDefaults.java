package eu.hexasis.baseline.server.config;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/** Platform-provided defaults for game-server event, language, and extension categories. */
public final class GameServerConfigDefaults {
	private static final Gson GSON = new Gson();
	private static final Pattern CATEGORY_NAME = Pattern.compile("[a-z][a-z0-9_]*");
	private static final Set<String> RESERVED_CATEGORIES = Set.of(
			"platform", "central_server", "this_server", "whitelist", "events", "language");

	private final Map<String, JsonObject> categories = new LinkedHashMap<>();

	/** Registers an event option and the default value written to the `events` category. */
	public GameServerConfigDefaults registerEvent(String key, String defaultValue) {
		return registerValue("events", key, defaultValue);
	}

	/** Registers a language message and the default value written to the `language` category. */
	public GameServerConfigDefaults registerLanguageMessage(String key, String defaultValue) {
		return registerValue("language", key, defaultValue);
	}

	/** Registers several language message defaults. */
	public GameServerConfigDefaults registerLanguageMessages(Map<String, String> defaultValues) {
		Objects.requireNonNull(defaultValues).forEach(this::registerLanguageMessage);
		return this;
	}

	/** Registers an additional object-valued root category and its default properties. */
	public GameServerConfigDefaults registerCategory(String name, Map<String, ?> defaultValues) {
		if (name == null || !CATEGORY_NAME.matcher(name).matches() || RESERVED_CATEGORIES.contains(name)) {
			throw new IllegalArgumentException("Invalid or reserved game-server category '" + name + "'");
		}
		JsonElement json = GSON.toJsonTree(Objects.requireNonNull(defaultValues));
		if (json == null || !json.isJsonObject()) {
			throw new IllegalArgumentException("Defaults for category '" + name + "' must be an object");
		}
		JsonObject defaults = json.getAsJsonObject();
		categories.computeIfAbsent(name, ignored -> new JsonObject());
		for (Map.Entry<String, JsonElement> entry : defaults.entrySet()) {
			registerValue(name, entry.getKey(), entry.getValue());
		}
		return this;
	}

	Map<String, JsonObject> categories() {
		Map<String, JsonObject> copies = new LinkedHashMap<>();
		categories.forEach((name, values) -> copies.put(name, values.deepCopy()));
		return copies;
	}

	private GameServerConfigDefaults registerValue(String category, String key, Object defaultValue) {
		if (key == null || key.isBlank()) {
			throw new IllegalArgumentException("Configuration keys must not be blank");
		}
		JsonObject values = categories.computeIfAbsent(category, ignored -> new JsonObject());
		if (values.has(key)) {
			throw new IllegalArgumentException(
					"Default for '" + category + "." + key + "' has already been registered");
		}
		JsonElement json = defaultValue instanceof JsonElement element
				? element.deepCopy() : GSON.toJsonTree(defaultValue);
		values.add(key, json == null ? com.google.gson.JsonNull.INSTANCE : json);
		return this;
	}
}