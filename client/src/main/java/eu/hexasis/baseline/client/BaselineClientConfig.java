package eu.hexasis.baseline.client;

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

public record BaselineClientConfig(
		URI endpoint,
		String serverId,
		String serverName,
		String channelLabel,
		String channelColorHex) {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public BaselineClientConfig {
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
		if (channelLabel == null || channelLabel.isBlank()) {
			throw new IllegalArgumentException("Baseline channel_label must not be blank");
		}
		if (channelColorHex == null || !channelColorHex.matches("#[0-9a-fA-F]{6}")) {
			throw new IllegalArgumentException("Baseline channel_color must be a hex value in #RRGGBB format");
		}
	}

	public static BaselineClientConfig loadOrCreate(
			Path configFile,
			String defaultServerId,
			String defaultServerName,
			String defaultChannelLabel,
			String defaultChannelColorHex) throws IOException {
		if (Files.notExists(configFile)) {
			Path parent = configFile.getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			Files.writeString(configFile, GSON.toJson(defaultConfig(
					defaultServerId, defaultServerName, defaultChannelLabel, defaultChannelColorHex)));
		}

		try {
			JsonElement parsed = JsonParser.parseString(Files.readString(configFile));
			if (!parsed.isJsonObject()) {
				throw new IllegalArgumentException("Config must be a JSON object");
			}
			JsonObject config = parsed.getAsJsonObject();
			return new BaselineClientConfig(
					URI.create(requireString(config, "url")),
					requireString(config, "server_id"),
					requireString(config, "server_name"),
					requireString(config, "channel_label"),
					requireString(config, "channel_color"));
		} catch (JsonParseException | IllegalArgumentException e) {
			throw new IOException("Invalid Baseline client config at " + configFile + ": " + e.getMessage(), e);
		}
	}

	private static JsonObject defaultConfig(
			String serverId, String serverName, String channelLabel, String channelColorHex) {
		JsonObject config = new JsonObject();
		config.addProperty("url", "ws://127.0.0.1:25579/baseline");
		config.addProperty("server_id", serverId);
		config.addProperty("server_name", serverName);
		config.addProperty("channel_label", channelLabel);
		config.addProperty("channel_color", channelColorHex);
		return config;
	}

	private static String requireString(JsonObject config, String key) {
		JsonElement value = config.get(key);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
			throw new IllegalArgumentException("Missing or invalid '" + key + "'");
		}
		return value.getAsString();
	}
}
