package eu.hexasis.baseline.protocol;

import java.util.UUID;

public record BaselineChatMessage(
		String sourceServerId,
		String sourceServerName,
		String channel,
		UUID playerUuid,
		String playerName,
		String message) {
}
