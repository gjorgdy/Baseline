package eu.hexasis.baseline.discord;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public record DiscordConfiguration(boolean enabled, String token, String guildId,
		Set<String> adminUserIds, String logChannelId, String statusCategoryId) {
	public DiscordConfiguration {
		adminUserIds = Set.copyOf(adminUserIds);
	}

	public static DiscordConfiguration load() throws IOException {
		return load(Path.of(".env"), System.getenv());
	}

	static DiscordConfiguration load(Path envFile, Map<String, String> environment) throws IOException {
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
				String value = entry.substring(separator + 1).strip();
				if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
					value = value.substring(1, value.length() - 1);
				} else if (value.length() >= 2 && value.startsWith("'") && value.endsWith("'")) {
					value = value.substring(1, value.length() - 1);
				}
				values.put(key, value);
			}
		}
		values.putAll(environment);
		String enabledValue = values.getOrDefault("DISCORD_ENABLED", "false");
		if (!enabledValue.equalsIgnoreCase("true") && !enabledValue.equalsIgnoreCase("false")) {
			throw new IllegalArgumentException("DISCORD_ENABLED must be true or false");
		}
		Set<String> adminIds = Arrays.stream(values.getOrDefault("DISCORD_ADMIN_USER_IDS", "").split(","))
				.map(String::strip)
				.filter(id -> !id.isEmpty())
				.collect(Collectors.toUnmodifiableSet());
		return new DiscordConfiguration(
				Boolean.parseBoolean(enabledValue),
				emptyToNull(values.get("DISCORD_TOKEN")),
				emptyToNull(values.get("DISCORD_GUILD_ID")),
				adminIds,
				emptyToNull(values.get("DISCORD_LOG_CHANNEL_ID")),
				emptyToNull(values.get("DISCORD_STATUS_CATEGORY_ID")));
	}

	public DiscordConfiguration withEnabled(boolean enabled) {
		return new DiscordConfiguration(enabled, token, guildId, adminUserIds, logChannelId, statusCategoryId);
	}

	public void validate() {
		if (!enabled) {
			return;
		}
		if (token == null || token.isBlank()) {
			throw new IllegalArgumentException("Discord is enabled but DISCORD_TOKEN is missing from .env");
		}
		if (isNotSnowflake(guildId)) {
			throw new IllegalArgumentException("Discord is enabled but DISCORD_GUILD_ID is missing or invalid");
		}
		if (adminUserIds.isEmpty() || adminUserIds.stream().anyMatch(id -> isNotSnowflake(id))) {
			throw new IllegalArgumentException(
					"Discord is enabled but DISCORD_ADMIN_USER_IDS must contain one or more numeric user IDs");
		}
		if (logChannelId != null && isNotSnowflake(logChannelId)) {
			throw new IllegalArgumentException("DISCORD_LOG_CHANNEL_ID must be a numeric Discord channel ID");
		}
		if (statusCategoryId != null && isNotSnowflake(statusCategoryId)) {
			throw new IllegalArgumentException("DISCORD_STATUS_CATEGORY_ID must be a numeric Discord channel ID");
		}
	}

	private static boolean isNotSnowflake(String id) {
		return id == null || !id.matches("[0-9]{1,24}");
	}

	private static String emptyToNull(String value) {
		return value == null || value.isBlank() ? null : value;
	}
}
