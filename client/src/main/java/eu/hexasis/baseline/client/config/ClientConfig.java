package eu.hexasis.baseline.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;
import eu.hexasis.baseline.protocol.BaselineProtocol;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

public record ClientConfig(
		URI endpoint,
		String serverId,
		String serverName,
		String profilePictureUrl,
		String channelLabel,
		String channelColorHex,
		String joinEventColorHex,
		String leaveEventColorHex,
		String deathEventColorHex,
		String advancementEventColorHex,
		String serverToken,
		boolean whitelistEnabled) {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public ClientConfig {
		if (endpoint == null || !("ws".equalsIgnoreCase(endpoint.getScheme())
				|| "wss".equalsIgnoreCase(endpoint.getScheme())) || endpoint.getHost() == null) {
			throw new IllegalArgumentException("Baseline URL must be a ws:// or wss:// URL with a host");
		}
		if (!BaselineProtocol.isValidServerId(serverId)) {
			throw new IllegalArgumentException("Baseline server_id must be lowercase kebab case");
		}
		if (serverName == null || serverName.isBlank() || serverName.length() > 128) {
			throw new IllegalArgumentException("Baseline server_name must be 1-128 non-blank characters");
		}
		if (serverToken != null && (serverToken.isBlank() || serverToken.length() > 256)) {
			throw new IllegalArgumentException("Baseline server_token must be 1-256 non-blank characters");
		}
		if (profilePictureUrl != null) {
			BaselineProtocol.validateImageUrl(profilePictureUrl, "server profile picture");
		}
		if (channelLabel == null || channelLabel.isBlank()) {
			throw new IllegalArgumentException("Baseline channel_label must not be blank");
		}
		if (channelColorHex == null || !channelColorHex.matches("#[0-9a-fA-F]{6}")) {
			throw new IllegalArgumentException("Baseline channel_color must be a hex value in #RRGGBB format");
		}
		validateColor(joinEventColorHex, "join_event_color");
		validateColor(leaveEventColorHex, "leave_event_color");
		validateColor(deathEventColorHex, "death_event_color");
		validateColor(advancementEventColorHex, "advancement_event_color");
	}

	public static ClientConfig loadOrCreate(
			Path configFile,
			String defaultServerId,
			String defaultServerName,
			String defaultChannelLabel,
			String defaultChannelColorHex) throws IOException {
		return load(configFile, defaultConfig(
				defaultServerId, defaultServerName, defaultChannelLabel, defaultChannelColorHex), true);
	}

	public static ClientConfig loadOrDefault(
			Path configFile,
			String defaultServerId,
			String defaultServerName,
			String defaultChannelLabel,
			String defaultChannelColorHex) throws IOException {
		return load(configFile, defaultConfig(
				defaultServerId, defaultServerName, defaultChannelLabel, defaultChannelColorHex), false);
	}

	private static ClientConfig load(Path configFile, JsonObject defaultConfiguration, boolean createIfMissing)
			throws IOException {
		if (Files.notExists(configFile)) {
			if (!createIfMissing) {
				return fromJson(defaultConfiguration);
			}
			Path parent = configFile.getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			Files.writeString(configFile, GSON.toJson(defaultConfiguration));
		}

		try {
			JsonElement parsed = JsonParser.parseString(Files.readString(configFile));
			if (!parsed.isJsonObject()) {
				throw new IllegalArgumentException("Config must be a JSON object");
			}
			return fromJson(parsed.getAsJsonObject());
		} catch (JsonParseException | IllegalArgumentException e) {
			throw new IOException("Invalid Baseline client config at " + configFile + ": " + e.getMessage(), e);
		}
	}

	private static ClientConfig fromJson(JsonObject config) {
		String channelColor = requireString(config, "channel_color");
		return new ClientConfig(
				URI.create(requireString(config, "url")),
				requireString(config, "server_id"),
				requireString(config, "server_name"),
				optionalString(config, "profile_picture_url"),
				requireString(config, "channel_label"),
				channelColor,
				optionalColor(config, "join_event_color", "#55FF55"),
				optionalColor(config, "leave_event_color", "#FFAA00"),
				optionalColor(config, "death_event_color", "#FF5555"),
				optionalColor(config, "advancement_event_color", "#AA55FF"),
				optionalString(config, "server_token"),
				optionalBoolean(config, "whitelist_enabled", false));
	}

	private static JsonObject defaultConfig(
			String serverId, String serverName, String channelLabel, String channelColorHex) {
		JsonObject config = new JsonObject();
		config.addProperty("url", "ws://127.0.0.1:25579/baseline");
		config.addProperty("server_id", serverId);
		config.addProperty("server_name", serverName);
		config.add("profile_picture_url", null);
		config.addProperty("channel_label", channelLabel);
		config.addProperty("channel_color", channelColorHex);
		config.addProperty("join_event_color", "#55FF55");
		config.addProperty("leave_event_color", "#FFAA00");
		config.addProperty("death_event_color", "#FF5555");
		config.addProperty("advancement_event_color", "#AA55FF");
		config.add("server_token", null);
		config.addProperty("whitelist_enabled", false);
		return config;
	}

	private static boolean optionalBoolean(JsonObject config, String key, boolean defaultValue) {
		JsonElement value = config.get(key);
		if (value == null) {
			return defaultValue;
		}
		if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
			throw new IllegalArgumentException("Invalid '" + key + "'");
		}
		return value.getAsBoolean();
	}

	private static void validateColor(String color, String key) {
		if (color == null || !color.matches("#[0-9a-fA-F]{6}")) {
			throw new IllegalArgumentException("Baseline " + key + " must be a hex value in #RRGGBB format");
		}
	}

	private static String optionalColor(JsonObject config, String key, String defaultValue) {
		JsonElement value = config.get(key);
		if (value == null) {
			return defaultValue;
		}
		if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
			throw new IllegalArgumentException("Invalid '" + key + "'");
		}
		return value.getAsString();
	}

	private static String optionalString(JsonObject config, String key) {
		JsonElement value = config.get(key);
		if (value == null || value.isJsonNull()) {
			return null;
		}
		if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
			throw new IllegalArgumentException("Invalid '" + key + "'");
		}
		return value.getAsString();
	}

	private static String requireString(JsonObject config, String key) {
		JsonElement value = config.get(key);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
			throw new IllegalArgumentException("Missing or invalid '" + key + "'");
		}
		return value.getAsString();
	}
}
