package eu.hexasis.baseline.central;

import eu.hexasis.baseline.admin.AdminBrandingImage;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.discord.Configuration;
import eu.hexasis.baseline.protocol.BaselineProtocol;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Persisted central-server settings managed from the local administration panel. */
record CentralSettings(Configuration discordConfiguration, String websocketPath, int webAdminPort, int websocketPort,
		String webAdminLogo, String serverName, String serverId) {
	static final String DEFAULT_SERVER_NAME = "Baseline";
	static final String DEFAULT_SERVER_ID = "baseline";
	static final int DEFAULT_WEB_ADMIN_PORT = 80;
	static final int DEFAULT_WEBSOCKET_PORT = 25579;
	private static final String VERSION_KEY = "settings_version";
	private static final String DISCORD_ENABLED_KEY = "discord_enabled";
	private static final String DISCORD_TOKEN_KEY = "discord_token";
	private static final String DISCORD_GUILD_ID_KEY = "discord_guild_id";
	private static final String DISCORD_ADMIN_USER_IDS_KEY = "discord_admin_user_ids";
	private static final String DISCORD_LOG_CHANNEL_ID_KEY = "discord_log_channel_id";
	private static final String DISCORD_STATUS_CATEGORY_ID_KEY = "discord_status_category_id";
	private static final String WEBSOCKET_PATH_KEY = "websocket_path";
	private static final String WEB_ADMIN_PORT_KEY = "web_admin_port";
	private static final String WEBSOCKET_PORT_KEY = "websocket_port";
	private static final String WEB_ADMIN_LOGO_KEY = "web_admin_logo";
	private static final String SERVER_NAME_KEY = "server_name";
	private static final String SERVER_ID_KEY = "server_id";

	CentralSettings(Configuration discordConfiguration, String websocketPath) {
		this(discordConfiguration, websocketPath, DEFAULT_WEB_ADMIN_PORT, DEFAULT_WEBSOCKET_PORT,
				AdminBrandingImage.DEFAULT_URL, DEFAULT_SERVER_NAME, DEFAULT_SERVER_ID);
	}

	CentralSettings(Configuration discordConfiguration, String websocketPath, String serverName, String serverId) {
		this(discordConfiguration, websocketPath, DEFAULT_WEB_ADMIN_PORT, DEFAULT_WEBSOCKET_PORT,
				AdminBrandingImage.DEFAULT_URL, serverName, serverId);
	}

	CentralSettings {
		if (discordConfiguration == null) {
			throw new IllegalArgumentException("Discord configuration is required");
		}
		websocketPath = WebSocketPath.normalize(websocketPath);
		validatePort(webAdminPort, "Web admin port");
		validatePort(websocketPort, "WebSocket port");
		webAdminLogo = AdminBrandingImage.normalizeUrl(webAdminLogo);
		if (serverName == null || serverName.isBlank() || serverName.strip().length() > 64) {
			throw new IllegalArgumentException("Central server name must contain 1 to 64 characters");
		}
		serverName = serverName.strip();
		if (serverId == null || !BaselineProtocol.isValidServerId(serverId)) {
			throw new IllegalArgumentException("Central server ID must use lowercase kebab case");
		}
	}

	static CentralSettings defaults() {
		return new CentralSettings(new Configuration(false, null, null, Set.of(), null, null),
				WebSocketPath.DEFAULT_PATH, DEFAULT_WEB_ADMIN_PORT, DEFAULT_WEBSOCKET_PORT,
				AdminBrandingImage.DEFAULT_URL, DEFAULT_SERVER_NAME, DEFAULT_SERVER_ID);
	}

	static int validatePort(int port, String name) {
		if (port < 1 || port > 65535) {
			throw new IllegalArgumentException(name + " must be between 1 and 65535");
		}
		return port;
	}

	static int parsePort(String value, String name) {
		try {
			return validatePort(Integer.parseInt(value), name);
		} catch (NumberFormatException exception) {
			throw new IllegalArgumentException(name + " must be between 1 and 65535", exception);
		}
	}

	static CentralSettings loadOrInitialize(AccountService accounts) throws SQLException {
		Map<String, String> storedSettings = accounts.applicationSettings();
		if (storedSettings.containsKey(VERSION_KEY)) {
			return fromStoredValues(storedSettings);
		}

		CentralSettings settings = defaults();
		accounts.saveApplicationSettings(settings.toStoredValues());
		return settings;
	}

	static CentralSettings fromStoredValuesOrDefaults(Map<String, String> values) {
		return values.containsKey(VERSION_KEY) ? fromStoredValues(values) : defaults();
	}

	Map<String, String> toStoredValues() {
		Configuration discord = discordConfiguration;
		Map<String, String> values = new LinkedHashMap<>();
		values.put(VERSION_KEY, "1");
		values.put(DISCORD_ENABLED_KEY, Boolean.toString(discord.enabled()));
		values.put(DISCORD_TOKEN_KEY, valueOrEmpty(discord.token()));
		values.put(DISCORD_GUILD_ID_KEY, valueOrEmpty(discord.guildId()));
		values.put(DISCORD_ADMIN_USER_IDS_KEY, discord.adminUserIds().stream().sorted()
				.collect(Collectors.joining(",")));
		values.put(DISCORD_LOG_CHANNEL_ID_KEY, valueOrEmpty(discord.logChannelId()));
		values.put(DISCORD_STATUS_CATEGORY_ID_KEY, valueOrEmpty(discord.statusCategoryId()));
		values.put(WEBSOCKET_PATH_KEY, websocketPath);
		values.put(WEB_ADMIN_PORT_KEY, Integer.toString(webAdminPort));
		values.put(WEBSOCKET_PORT_KEY, Integer.toString(websocketPort));
		values.put(WEB_ADMIN_LOGO_KEY, webAdminLogo);
		values.put(SERVER_NAME_KEY, serverName);
		values.put(SERVER_ID_KEY, serverId);
		return Map.copyOf(values);
	}

	private static CentralSettings fromStoredValues(Map<String, String> values) {
		if (!"1".equals(values.get(VERSION_KEY))) {
			throw new IllegalStateException("Unsupported central settings version");
		}
		String enabledValue = values.getOrDefault(DISCORD_ENABLED_KEY, "false");
		if (!enabledValue.equals("true") && !enabledValue.equals("false")) {
			throw new IllegalStateException("Stored Discord enabled setting is invalid");
		}
		Set<String> adminUserIds = Arrays.stream(values.getOrDefault(DISCORD_ADMIN_USER_IDS_KEY, "").split(","))
				.map(String::strip)
				.filter(id -> !id.isEmpty())
				.collect(Collectors.toUnmodifiableSet());
		Configuration discord = new Configuration(
				Boolean.parseBoolean(enabledValue), emptyToNull(values.get(DISCORD_TOKEN_KEY)),
				emptyToNull(values.get(DISCORD_GUILD_ID_KEY)), adminUserIds,
				emptyToNull(values.get(DISCORD_LOG_CHANNEL_ID_KEY)),
				emptyToNull(values.get(DISCORD_STATUS_CATEGORY_ID_KEY)));
		return new CentralSettings(discord,
				values.getOrDefault(WEBSOCKET_PATH_KEY, WebSocketPath.DEFAULT_PATH),
				parseStoredPort(values.get(WEB_ADMIN_PORT_KEY), DEFAULT_WEB_ADMIN_PORT, "Web admin port"),
				parseStoredPort(values.get(WEBSOCKET_PORT_KEY), DEFAULT_WEBSOCKET_PORT, "WebSocket port"),
				values.getOrDefault(WEB_ADMIN_LOGO_KEY, AdminBrandingImage.DEFAULT_URL),
				values.getOrDefault(SERVER_NAME_KEY, DEFAULT_SERVER_NAME),
				values.getOrDefault(SERVER_ID_KEY, DEFAULT_SERVER_ID));
	}

	private static int parseStoredPort(String value, int defaultValue, String name) {
		if (value == null) {
			return defaultValue;
		}
		try {
			return parsePort(value, name);
		} catch (IllegalArgumentException exception) {
			throw new IllegalStateException("Stored " + name + " is invalid", exception);
		}
	}

	private static String valueOrEmpty(String value) {
		return value == null ? "" : value;
	}

	private static String emptyToNull(String value) {
		return value == null || value.isBlank() ? null : value;
	}
}