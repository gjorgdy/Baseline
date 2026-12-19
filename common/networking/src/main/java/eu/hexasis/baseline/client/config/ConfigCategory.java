package eu.hexasis.baseline.client.config;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Map;

/** An immutable object-valued section of a client or game-server configuration. */
public final class ConfigCategory {
	private static final Gson GSON = new Gson();
	private static final ConfigCategory EMPTY = new ConfigCategory(new JsonObject());

	private final JsonObject values;

	ConfigCategory(JsonObject values) {
		this.values = values.deepCopy();
	}

	public static ConfigCategory empty() {
		return EMPTY;
	}

	public static ConfigCategory of(Map<String, ?> values) {
		JsonElement json = GSON.toJsonTree(values);
		if (!json.isJsonObject()) {
			throw new IllegalArgumentException("Configuration category values must be an object");
		}
		return new ConfigCategory(json.getAsJsonObject());
	}

	public boolean isEmpty() {
		return values.size() == 0;
	}

	public boolean has(String key) {
		return values.has(key);
	}

	public JsonElement value(String key) {
		JsonElement value = values.get(key);
		return value == null ? null : value.deepCopy();
	}

	public String string(String key) {
		return string(key, null);
	}

	public String string(String key, String defaultValue) {
		JsonElement value = values.get(key);
		if (value == null || value.isJsonNull()) {
			return defaultValue;
		}
		if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
			throw new IllegalArgumentException("Configuration value '" + key + "' must be a string");
		}
		return value.getAsString();
	}

	public String requireString(String key) {
		String value = string(key);
		if (value == null) {
			throw new IllegalArgumentException("Missing configuration value '" + key + "'");
		}
		return value;
	}

	public boolean booleanValue(String key, boolean defaultValue) {
		JsonElement value = values.get(key);
		if (value == null || value.isJsonNull()) {
			return defaultValue;
		}
		if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
			throw new IllegalArgumentException("Configuration value '" + key + "' must be a boolean");
		}
		return value.getAsBoolean();
	}

	public ConfigCategory object(String key) {
		JsonElement value = values.get(key);
		if (value == null || !value.isJsonObject()) {
			throw new IllegalArgumentException("Configuration value '" + key + "' must be an object");
		}
		return new ConfigCategory(value.getAsJsonObject());
	}

	public JsonObject toJsonObject() {
		return values.deepCopy();
	}
}