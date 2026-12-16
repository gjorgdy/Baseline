package eu.hexasis.baseline.discord;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Discord settings loaded from environment variables, with the configured fields tracked for UI precedence. */
public record DiscordEnvironmentSettings(Configuration configuration, Set<String> configuredVariables) {
	private static final String ENABLED = "DISCORD_ENABLED";
	private static final String TOKEN = "DISCORD_TOKEN";
	private static final String GUILD_ID = "DISCORD_GUILD_ID";
	private static final String ADMIN_USER_IDS = "DISCORD_ADMIN_USER_IDS";
	private static final String LOG_CHANNEL_ID = "DISCORD_LOG_CHANNEL_ID";
	private static final String STATUS_CATEGORY_ID = "DISCORD_STATUS_CATEGORY_ID";
	private static final Set<String> DISCORD_VARIABLES = Set.of(
			ENABLED, TOKEN, GUILD_ID, ADMIN_USER_IDS, LOG_CHANNEL_ID, STATUS_CATEGORY_ID);

	public DiscordEnvironmentSettings {
		if (configuration == null || configuredVariables == null) {
			throw new IllegalArgumentException("Discord environment settings are required");
		}
		configuredVariables = Set.copyOf(configuredVariables);
	}

	/**
	 * Reads Discord settings from a dotenv file, with process environment values taking precedence.
	 *
	 * @param envFile dotenv file to read when present
	 * @param environment process environment values
	 * @return Discord environment settings and the variables explicitly assigned
	 * @throws IOException if the dotenv file cannot be read
	 */
	public static DiscordEnvironmentSettings load(Path envFile, Map<String, String> environment) throws IOException {
		if (envFile == null || environment == null) {
			throw new IllegalArgumentException("Discord environment file and values are required");
		}
		Map<String, String> values = new LinkedHashMap<>();
		if (Files.exists(envFile)) {
			for (String line : Files.readAllLines(envFile)) {
				String entry = line.strip();
				if (entry.isEmpty() || entry.startsWith("#")) {
					continue;
				}
				int separator = entry.indexOf('=');
				if (separator <= 0) {
					throw new IllegalArgumentException("Invalid .env entry: " + entry);
				}
				String key = entry.substring(0, separator).strip();
				String value = unquote(entry.substring(separator + 1).strip());
				values.put(key, value);
			}
		}
		values.putAll(environment);
		return fromEnvironment(values);
	}

	/**
	 * Creates Discord environment settings from already merged environment values.
	 *
	 * @param environment merged dotenv and process environment values
	 * @return Discord environment settings and the variables explicitly assigned
	 */
	public static DiscordEnvironmentSettings fromEnvironment(Map<String, String> environment) {
		if (environment == null) {
			throw new IllegalArgumentException("Discord environment values are required");
		}
		Set<String> configuredVariables = environment.keySet().stream()
				.filter(DISCORD_VARIABLES::contains)
				.collect(java.util.stream.Collectors.toUnmodifiableSet());
		return new DiscordEnvironmentSettings(Configuration.fromEnvironmentValues(environment), configuredVariables);
	}

	/** @return empty environment settings that do not override stored Discord settings */
	public static DiscordEnvironmentSettings empty() {
		return new DiscordEnvironmentSettings(new Configuration(false, null, null, Set.of(), null, null), Set.of());
	}

	/**
	 * Applies explicitly configured environment fields over a stored Discord configuration.
	 *
	 * @param storedConfiguration fallback values persisted by the admin panel
	 * @return effective configuration with environment values taking precedence
	 */
	public Configuration applyTo(Configuration storedConfiguration) {
		if (storedConfiguration == null) {
			throw new IllegalArgumentException("Stored Discord configuration is required");
		}
		return new Configuration(
				configuredVariables.contains(ENABLED) ? configuration.enabled() : storedConfiguration.enabled(),
				configuredVariables.contains(TOKEN) ? configuration.token() : storedConfiguration.token(),
				configuredVariables.contains(GUILD_ID) ? configuration.guildId() : storedConfiguration.guildId(),
				configuredVariables.contains(ADMIN_USER_IDS) ? configuration.adminUserIds()
						: storedConfiguration.adminUserIds(),
				configuredVariables.contains(LOG_CHANNEL_ID) ? configuration.logChannelId()
						: storedConfiguration.logChannelId(),
				configuredVariables.contains(STATUS_CATEGORY_ID) ? configuration.statusCategoryId()
						: storedConfiguration.statusCategoryId());
	}

	/**
	 * Indicates whether a Discord setting is assigned through the environment.
	 *
	 * @param variable Discord environment variable name
	 * @return true when the variable is explicitly assigned
	 */
	public boolean isConfigured(String variable) {
		return configuredVariables.contains(variable);
	}

	private static String unquote(String value) {
		if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
			return value.substring(1, value.length() - 1);
		}
		if (value.length() >= 2 && value.startsWith("'") && value.endsWith("'")) {
			return value.substring(1, value.length() - 1);
		}
		return value;
	}
}