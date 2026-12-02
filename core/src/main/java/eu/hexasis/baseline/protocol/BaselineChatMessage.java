package eu.hexasis.baseline.protocol;

public record BaselineChatMessage(
		String sourceServerId,
		String sourceServerName,
		String channel,
		BaselineUser user,
		String message) {
}
