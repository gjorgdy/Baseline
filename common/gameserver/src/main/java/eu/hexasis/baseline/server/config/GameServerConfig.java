package eu.hexasis.baseline.server.config;

import com.google.gson.JsonObject;
import eu.hexasis.baseline.client.config.ClientConfig;
import eu.hexasis.baseline.client.config.ConfigCategory;
import eu.hexasis.baseline.client.config.LanguageConfig;
import eu.hexasis.baseline.protocol.BaselineProtocol;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Pattern;

/** Shared relay configuration extended with game-server identity and platform-registered categories. */
public final class GameServerConfig extends ClientConfig {
	private static final Pattern ROLE_ID_PATTERN = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");

	private final String serverId;
	private final ConfigCategory thisServer;
	private final ConfigCategory whitelist;
	private final ConfigCategory events;
	private final LanguageConfig language;

	private GameServerConfig(JsonObject configuration) {
		super(configuration);
		thisServer = requiredCategory("this_server");
		serverId = thisServer.requireString("id");
		if (!BaselineProtocol.isValidServerId(serverId)) {
			throw new IllegalArgumentException("Server ID must be lowercase kebab case");
		}
		whitelist = requiredCategory("whitelist");
		events = requiredCategory("events");
		language = LanguageConfig.from(requiredCategory("language"));
		validateThisServer();
		validateWhitelist();
		validateEventColors();
	}

	public static GameServerConfig fromJson(JsonObject configuration) {
		return new GameServerConfig(configuration);
	}

	public static GameServerConfig loadOrCreate(
			Path configFile,
			String defaultServerId,
			String defaultServerName,
			String defaultChannelLabel,
			String defaultChannelColorHex,
			String platform,
			GameServerConfigDefaults configDefaults) throws IOException {
		return load(configFile, defaultServerId, defaultServerName, defaultChannelLabel,
				defaultChannelColorHex, platform, configDefaults, true);
	}

	public static GameServerConfig loadOrCreate(
			Path configFile,
			String defaultServerId,
			String defaultServerName,
			String defaultChannelLabel,
			String defaultChannelColorHex,
			String platform) throws IOException {
		return loadOrCreate(configFile, defaultServerId, defaultServerName,
				defaultChannelLabel, defaultChannelColorHex, platform, new GameServerConfigDefaults());
	}

	public static GameServerConfig loadOrDefault(
			Path configFile,
			String defaultServerId,
			String defaultServerName,
			String defaultChannelLabel,
			String defaultChannelColorHex,
			String platform,
			GameServerConfigDefaults configDefaults) throws IOException {
		return load(configFile, defaultServerId, defaultServerName, defaultChannelLabel,
				defaultChannelColorHex, platform, configDefaults, false);
	}

	public static GameServerConfig loadOrDefault(
			Path configFile,
			String defaultServerId,
			String defaultServerName,
			String defaultChannelLabel,
			String defaultChannelColorHex,
			String platform) throws IOException {
		return loadOrDefault(configFile, defaultServerId, defaultServerName,
				defaultChannelLabel, defaultChannelColorHex, platform, new GameServerConfigDefaults());
	}

	public String serverId() {
		return serverId;
	}

	public String serverName() {
		return thisServer.requireString("display_name");
	}

	public String profilePictureUrl() {
		return thisServer.string("profile_picture_url");
	}

	public String channelLabel() {
		return thisServer.requireString("label");
	}

	public String channelColorHex() {
		return thisServer.requireString("color");
	}

	public ConfigCategory thisServer() {
		return thisServer;
	}

	public ConfigCategory whitelist() {
		return whitelist;
	}

	public ConfigCategory events() {
		return events;
	}

	public String joinEventColorHex() {
		return events.string("join_color");
	}

	public String leaveEventColorHex() {
		return events.string("leave_color");
	}

	public String deathEventColorHex() {
		return events.string("death_color");
	}

	public String advancementEventColorHex() {
		return events.string("advancement_color");
	}

	public String dimensionChangedEventColorHex() {
		return events.string("dimension_changed_color");
	}

	public LanguageConfig language() {
		return language;
	}

	public boolean whitelistEnabled() {
		return whitelist.booleanValue("enabled", true);
	}

	public String whitelistServerId() {
		return whitelist.string("server_id");
	}

	public String whitelistRoleId() {
		return whitelist.requireString("role_id");
	}

	private static GameServerConfig load(
			Path configFile,
			String defaultServerId,
			String defaultServerName,
			String defaultChannelLabel,
			String defaultChannelColorHex,
			String platform,
			GameServerConfigDefaults configDefaults,
			boolean createIfMissing) throws IOException {
		JsonObject defaults = defaultClientConfiguration(platform);
		defaults.add("this_server", thisServerDefaults(
				defaultServerId, defaultServerName, defaultChannelLabel, defaultChannelColorHex));
		defaults.add("whitelist", whitelistDefaults());
		defaults.add("events", new JsonObject());
		defaults.add("language", new JsonObject());
		for (Map.Entry<String, JsonObject> entry : configDefaults.categories().entrySet()) {
			defaults.add(entry.getKey(), entry.getValue());
		}
		return new GameServerConfig(loadConfiguration(configFile, defaults, createIfMissing));
	}

	private static JsonObject thisServerDefaults(
			String serverId, String serverName, String channelLabel, String channelColorHex) {
		JsonObject defaults = new JsonObject();
		defaults.addProperty("id", serverId);
		defaults.addProperty("display_name", serverName);
		defaults.add("profile_picture_url", null);
		defaults.addProperty("label", channelLabel);
		defaults.addProperty("color", channelColorHex);
		return defaults;
	}

	private static JsonObject whitelistDefaults() {
		JsonObject defaults = new JsonObject();
		defaults.addProperty("enabled", true);
		defaults.add("server_id", null);
		defaults.addProperty("role_id", "whitelist");
		return defaults;
	}

	private ConfigCategory requiredCategory(String name) {
		if (!categories().containsKey(name)) {
			throw new IllegalArgumentException("Missing configuration category '" + name + "'");
		}
		return category(name);
	}

	private void validateThisServer() {
		String displayName = thisServer.requireString("display_name");
		if (displayName.isBlank() || displayName.length() > 128) {
			throw new IllegalArgumentException("Server name must be 1-128 non-blank characters");
		}
		String profilePictureUrl = thisServer.string("profile_picture_url");
		if (profilePictureUrl != null) {
			BaselineProtocol.validateImageUrl(profilePictureUrl, "server profile picture");
		}
		if (thisServer.requireString("label").isBlank()) {
			throw new IllegalArgumentException("Channel label must not be blank");
		}
		validateColor(thisServer.requireString("color"), "channel color");
	}

	private void validateWhitelist() {
		String whitelistServerId = whitelist.string("server_id");
		if (whitelistServerId != null && !"*".equals(whitelistServerId)
				&& !BaselineProtocol.isValidServerId(whitelistServerId)) {
			throw new IllegalArgumentException("Whitelist server ID must be '*' or lowercase kebab case");
		}
		String whitelistRoleId = whitelist.requireString("role_id");
		if (!ROLE_ID_PATTERN.matcher(whitelistRoleId).matches()) {
			throw new IllegalArgumentException("Whitelist role ID must be lowercase kebab case");
		}
	}

	private void validateEventColors() {
		validateOptionalColor("join_color");
		validateOptionalColor("leave_color");
		validateOptionalColor("death_color");
		validateOptionalColor("advancement_color");
		validateOptionalColor("dimension_changed_color");
	}

	private void validateOptionalColor(String key) {
		String color = events.string(key);
		if (color != null) {
			validateColor(color, key);
		}
	}

	private static void validateColor(String color, String key) {
		if (color == null || !color.matches("#[0-9a-fA-F]{6}")) {
			throw new IllegalArgumentException(key + " must be a hex value in #RRGGBB format");
		}
	}
}