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
import java.util.regex.Pattern;

public record Config(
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
		boolean whitelistEnabled,
		String whitelistServerId,
		String whitelistRoleId,
		LanguageConfig language) {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().serializeNulls().create();
	private static final Pattern ROLE_ID_PATTERN = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");

	public Config(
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
		this(endpoint, serverId, serverName, profilePictureUrl, channelLabel, channelColorHex,
				joinEventColorHex, leaveEventColorHex, deathEventColorHex, advancementEventColorHex,
				serverToken, whitelistEnabled, null, "whitelist", LanguageConfig.defaults());
	}

	public Config(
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
			boolean whitelistEnabled,
			String whitelistServerId,
			String whitelistRoleId) {
		this(endpoint, serverId, serverName, profilePictureUrl, channelLabel, channelColorHex,
				joinEventColorHex, leaveEventColorHex, deathEventColorHex, advancementEventColorHex,
				serverToken, whitelistEnabled, whitelistServerId, whitelistRoleId, LanguageConfig.defaults());
	}

	public Config {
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
		if (whitelistServerId != null && !"*".equals(whitelistServerId)
				&& !BaselineProtocol.isValidServerId(whitelistServerId)) {
			throw new IllegalArgumentException("Baseline whitelist server_id must be '*' or lowercase kebab case");
		}
		if (whitelistRoleId == null || !ROLE_ID_PATTERN.matcher(whitelistRoleId).matches()) {
			throw new IllegalArgumentException("Baseline whitelist role_id must be lowercase kebab case");
		}
		if (language == null) {
			language = LanguageConfig.defaults();
		}
	}

	public static Config loadOrCreate(
			Path configFile,
			String defaultServerId,
			String defaultServerName,
			String defaultChannelLabel,
			String defaultChannelColorHex) throws IOException {
		return load(configFile, defaultConfig(
				defaultServerId, defaultServerName, defaultChannelLabel, defaultChannelColorHex), null, true);
	}

	public static Config loadOrCreate(
			Path configFile,
			Path legacyConfigFile,
			String defaultServerId,
			String defaultServerName,
			String defaultChannelLabel,
			String defaultChannelColorHex) throws IOException {
		return load(configFile, defaultConfig(
				defaultServerId, defaultServerName, defaultChannelLabel, defaultChannelColorHex), legacyConfigFile, true);
	}

	public static Config loadOrDefault(
			Path configFile,
			String defaultServerId,
			String defaultServerName,
			String defaultChannelLabel,
			String defaultChannelColorHex) throws IOException {
		return load(configFile, defaultConfig(
				defaultServerId, defaultServerName, defaultChannelLabel, defaultChannelColorHex), null, false);
	}

	public static Config loadOrDefault(
			Path configFile,
			Path legacyConfigFile,
			String defaultServerId,
			String defaultServerName,
			String defaultChannelLabel,
			String defaultChannelColorHex) throws IOException {
		return load(configFile, defaultConfig(
				defaultServerId, defaultServerName, defaultChannelLabel, defaultChannelColorHex), legacyConfigFile, false);
	}

	private static Config load(
			Path configFile, JsonObject defaultConfiguration, Path legacyConfigFile, boolean createIfMissing)
			throws IOException {
		if (Files.exists(configFile)) {
			return parseConfig(configFile);
		}

		if (legacyConfigFile != null && Files.exists(legacyConfigFile)) {
			JsonObject migrated = migrateLegacyConfig(legacyConfigFile);
			Config migratedConfig = fromJson(migrated);
			writeConfig(configFile, migrated);
			Files.delete(legacyConfigFile);
			return migratedConfig;
		}

		if (createIfMissing) {
			writeConfig(configFile, defaultConfiguration);
		}
		return fromJson(defaultConfiguration);
	}

	private static Config parseConfig(Path configFile) throws IOException {
		try {
			JsonElement parsed = JsonParser.parseString(Files.readString(configFile));
			if (!parsed.isJsonObject()) {
				throw new IllegalArgumentException("Config must be a JSON5 object");
			}
			JsonObject json = parsed.getAsJsonObject();
			return fromJson(json.has("central_server") ? json : migrateLegacyConfig(json));
		} catch (JsonParseException | IllegalArgumentException e) {
			throw new IOException("Invalid Baseline client config at " + configFile + ": " + e.getMessage(), e);
		}
	}

	private static JsonObject migrateLegacyConfig(Path legacyConfigFile) throws IOException {
		try {
			JsonElement parsed = JsonParser.parseString(Files.readString(legacyConfigFile));
			if (!parsed.isJsonObject()) {
				throw new IllegalArgumentException("Legacy config must be a JSON object");
			}
			return migrateLegacyConfig(parsed.getAsJsonObject());
		} catch (JsonParseException | IllegalArgumentException e) {
			throw new IOException("Invalid legacy Baseline client config at " + legacyConfigFile + ": "
					+ e.getMessage(), e);
		}
	}

	private static JsonObject migrateLegacyConfig(JsonObject legacy) {
		JsonObject migrated = new JsonObject();
		JsonObject centralServer = new JsonObject();
		copyProperty(legacy, centralServer, "url", "url");
		copyProperty(legacy, centralServer, "server_token", "access_token");
		migrated.add("central_server", centralServer);

		JsonObject thisServer = new JsonObject();
		copyProperty(legacy, thisServer, "server_id", "id");
		copyProperty(legacy, thisServer, "server_name", "display_name");
		copyProperty(legacy, thisServer, "profile_picture_url", "profile_picture_url");
		copyProperty(legacy, thisServer, "channel_label", "label");
		copyProperty(legacy, thisServer, "channel_color", "color");
		migrated.add("this_server", thisServer);

		JsonObject events = new JsonObject();
		copyProperty(legacy, events, "join_event_color", "join_color");
		copyProperty(legacy, events, "leave_event_color", "leave_color");
		copyProperty(legacy, events, "death_event_color", "death_color");
		copyProperty(legacy, events, "advancement_event_color", "advancement_color");
		migrated.add("events", events);

		JsonObject whitelist = new JsonObject();
		copyProperty(legacy, whitelist, "whitelist_enabled", "enabled");
		whitelist.add("server_id", null);
		whitelist.addProperty("role_id", "whitelist");
		migrated.add("whitelist", whitelist);
		migrated.add("language", languageJson(LanguageConfig.defaults()));
		return migrated;
	}

	private static void copyProperty(JsonObject source, JsonObject destination, String sourceKey, String targetKey) {
		if (source.has(sourceKey)) {
			destination.add(targetKey, source.get(sourceKey).deepCopy());
		}
	}

	private static void writeConfig(Path configFile, JsonObject configuration) throws IOException {
		Path parent = configFile.getParent();
		if (parent != null) {
			Files.createDirectories(parent);
		}
		String json5 = """
				{
			  // Connection details for the central Baseline server.
			  "central_server": %s,
			  // Identity and chat presentation for this Minecraft server.
			  "this_server": %s,
			  // Embed colors used for Minecraft server events.
			  "events": %s,
			  // Role-based access control for Minecraft joins.
			  "whitelist": %s,
			  // Text displayed by Baseline in the Minecraft server.
			  "language": %s
			}
				""".formatted(
				indentJson(GSON.toJson(configuration.get("central_server"))),
				indentJson(GSON.toJson(configuration.get("this_server"))),
				indentJson(GSON.toJson(configuration.get("events"))),
				indentJson(GSON.toJson(configuration.get("whitelist"))),
				indentJson(GSON.toJson(configuration.get("language"))));
		Files.writeString(configFile, json5);
	}

	private static String indentJson(String json) {
		return json.replace("\n", "\n  ");
	}

	private static Config fromJson(JsonObject config) {
		JsonObject centralServer = requireObject(config, "central_server");
		JsonObject thisServer = requireObject(config, "this_server");
		JsonObject events = optionalObject(config, "events");
		JsonObject whitelist = requireObject(config, "whitelist");
		JsonObject language = optionalObject(config, "language");
		return new Config(
				URI.create(requireString(centralServer, "url")),
				requireString(thisServer, "id"),
				requireString(thisServer, "display_name"),
				optionalString(thisServer, "profile_picture_url"),
				requireString(thisServer, "label"),
				requireString(thisServer, "color"),
				optionalColor(events, "join_color", "#55FF55"),
				optionalColor(events, "leave_color", "#FFAA00"),
				optionalColor(events, "death_color", "#FF5555"),
				optionalColor(events, "advancement_color", "#AA55FF"),
				optionalString(centralServer, "access_token"),
				optionalBoolean(whitelist, "enabled", true),
				optionalString(whitelist, "server_id"),
				optionalString(whitelist, "role_id") == null
						? "whitelist" : requireString(whitelist, "role_id"),
				languageConfig(language));
	}

	private static LanguageConfig languageConfig(JsonObject language) {
		LanguageConfig defaults = LanguageConfig.defaults();
		return new LanguageConfig(
				optionalString(language, "whitelist_login_denied", defaults.whitelistLoginDenied()),
				optionalString(language, "whitelist_access_revoked", defaults.whitelistAccessRevoked()),
				optionalString(language, "message_send_failed", defaults.messageSendFailedTemplate()),
				optionalString(language, "image_share_failed", defaults.imageShareFailedTemplate()),
				optionalString(language, "baseline_busy", defaults.baselineBusy()),
				optionalString(language, "baseline_not_ready", defaults.baselineNotReady()),
				optionalString(language, "baseline_not_connected", defaults.baselineNotConnected()),
				optionalString(language, "image_upload_queue_full", defaults.imageUploadQueueFull()),
				optionalString(language, "image_upload_busy", defaults.imageUploadBusy()),
				optionalString(language, "image_upload_failed", defaults.imageUploadFailed()),
				optionalString(language, "private_messaging_unavailable", defaults.privateMessagingUnavailable()),
				optionalString(language, "private_message_send_failed", defaults.privateMessageSendFailed()),
				optionalString(language, "private_message_sent", defaults.privateMessageSent()),
				optionalString(language, "private_message_invalid_target", defaults.privateMessageInvalidTarget()),
				optionalString(language, "private_message_sender_unavailable", defaults.privateMessageSenderUnavailable()),
				optionalString(language, "private_message_recipient_unavailable",
						defaults.privateMessageRecipientUnavailable()),
				optionalString(language, "private_message_recipient_ambiguous",
						defaults.privateMessageRecipientAmbiguous()));
	}

	private static JsonObject defaultConfig(
			String serverId, String serverName, String channelLabel, String channelColorHex) {
		JsonObject config = new JsonObject();
		JsonObject centralServer = new JsonObject();
		centralServer.addProperty("url", "ws://127.0.0.1:25579/baseline");
		centralServer.add("access_token", null);
		config.add("central_server", centralServer);

		JsonObject thisServer = new JsonObject();
		thisServer.addProperty("id", serverId);
		thisServer.addProperty("display_name", serverName);
		thisServer.add("profile_picture_url", null);
		thisServer.addProperty("label", channelLabel);
		thisServer.addProperty("color", channelColorHex);
		config.add("this_server", thisServer);

		JsonObject events = new JsonObject();
		events.addProperty("join_color", "#55FF55");
		events.addProperty("leave_color", "#FFAA00");
		events.addProperty("death_color", "#FF5555");
		events.addProperty("advancement_color", "#AA55FF");
		config.add("events", events);

		JsonObject whitelist = new JsonObject();
		whitelist.addProperty("enabled", true);
		whitelist.add("server_id", null);
		whitelist.addProperty("role_id", "whitelist");
		config.add("whitelist", whitelist);

		config.add("language", languageJson(LanguageConfig.defaults()));
		return config;
	}

	private static JsonObject languageJson(LanguageConfig language) {
		JsonObject json = new JsonObject();
		json.addProperty("whitelist_login_denied", language.whitelistLoginDenied());
		json.addProperty("whitelist_access_revoked", language.whitelistAccessRevoked());
		json.addProperty("message_send_failed", language.messageSendFailedTemplate());
		json.addProperty("image_share_failed", language.imageShareFailedTemplate());
		json.addProperty("baseline_busy", language.baselineBusy());
		json.addProperty("baseline_not_ready", language.baselineNotReady());
		json.addProperty("baseline_not_connected", language.baselineNotConnected());
		json.addProperty("image_upload_queue_full", language.imageUploadQueueFull());
		json.addProperty("image_upload_busy", language.imageUploadBusy());
		json.addProperty("image_upload_failed", language.imageUploadFailed());
		json.addProperty("private_messaging_unavailable", language.privateMessagingUnavailable());
		json.addProperty("private_message_send_failed", language.privateMessageSendFailed());
		json.addProperty("private_message_sent", language.privateMessageSent());
		json.addProperty("private_message_invalid_target", language.privateMessageInvalidTarget());
		json.addProperty("private_message_sender_unavailable", language.privateMessageSenderUnavailable());
		json.addProperty("private_message_recipient_unavailable", language.privateMessageRecipientUnavailable());
		json.addProperty("private_message_recipient_ambiguous", language.privateMessageRecipientAmbiguous());
		return json;
	}

	private static JsonObject requireObject(JsonObject config, String key) {
		JsonElement value = config.get(key);
		if (value == null || !value.isJsonObject()) {
			throw new IllegalArgumentException("Missing or invalid '" + key + "'");
		}
		return value.getAsJsonObject();
	}

	private static JsonObject optionalObject(JsonObject config, String key) {
		JsonElement value = config.get(key);
		if (value == null) {
			return new JsonObject();
		}
		if (!value.isJsonObject()) {
			throw new IllegalArgumentException("Invalid '" + key + "'");
		}
		return value.getAsJsonObject();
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

	private static String optionalString(JsonObject config, String key, String defaultValue) {
		String value = optionalString(config, key);
		return value == null ? defaultValue : value;
	}

	private static String requireString(JsonObject config, String key) {
		JsonElement value = config.get(key);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
			throw new IllegalArgumentException("Missing or invalid '" + key + "'");
		}
		return value.getAsString();
	}
}
