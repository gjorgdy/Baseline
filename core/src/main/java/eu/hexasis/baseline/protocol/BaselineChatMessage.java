package eu.hexasis.baseline.protocol;

public record BaselineChatMessage(
		String sourceServerId,
		String sourceServerName,
		String channel,
		BaselineUser user,
		String message,
		String sourcePlatform,
		String sourceUsername,
		String replyToNickname,
		String replyToMessage) {
	public BaselineChatMessage(
			String sourceServerId, String sourceServerName, String channel, BaselineUser user, String message,
			String sourcePlatform, String sourceUsername) {
		this(sourceServerId, sourceServerName, channel, user, message, sourcePlatform, sourceUsername, null, null);
	}

	public BaselineChatMessage(
			String sourceServerId, String sourceServerName, String channel, BaselineUser user, String message) {
		this(sourceServerId, sourceServerName, channel, user, message,
				sourceServerId.equals("discord") ? "Discord" : "Minecraft", null, null, null);
	}
}
