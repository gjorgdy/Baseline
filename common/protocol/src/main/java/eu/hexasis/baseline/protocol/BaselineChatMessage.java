package eu.hexasis.baseline.protocol;

import java.util.Map;

public record BaselineChatMessage(
		String sourceServerId,
		String sourceServerName,
		String channel,
		BaselineUser user,
		String message,
		String sourcePlatform,
		String sourceUsername,
		String replyToNickname,
		String replyToMessage,
		Map<String, String> mentionColors) {
	public BaselineChatMessage {
		if (mentionColors == null) {
			throw new IllegalArgumentException("Mention colors must not be null");
		}
		for (Map.Entry<String, String> entry : mentionColors.entrySet()) {
			String displayName = entry.getKey();
			if (displayName == null || displayName.isBlank()
					|| displayName.length() > BaselineProtocol.MAX_MENTION_DISPLAY_NAME_LENGTH
					|| displayName.chars().anyMatch(Character::isISOControl)) {
				throw new IllegalArgumentException("Mention color names must be safe display names");
			}
			if (entry.getValue() == null || !entry.getValue().matches("#[0-9A-Fa-f]{6}")) {
				throw new IllegalArgumentException("Mention colors must use #RRGGBB format");
			}
		}
		mentionColors = Map.copyOf(mentionColors);
	}

	public BaselineChatMessage(
			String sourceServerId, String sourceServerName, String channel, BaselineUser user, String message,
			String sourcePlatform, String sourceUsername, String replyToNickname, String replyToMessage) {
		this(sourceServerId, sourceServerName, channel, user, message, sourcePlatform, sourceUsername,
			replyToNickname, replyToMessage, Map.of());
	}

	public BaselineChatMessage(
			String sourceServerId, String sourceServerName, String channel, BaselineUser user, String message,
			String sourcePlatform, String sourceUsername) {
		this(sourceServerId, sourceServerName, channel, user, message, sourcePlatform, sourceUsername,
			null, null, Map.of());
	}

	public BaselineChatMessage(
			String sourceServerId, String sourceServerName, String channel, BaselineUser user, String message) {
		this(sourceServerId, sourceServerName, channel, user, message,
				sourceServerId.equals("discord") ? "Discord" : "Minecraft", null, null, null, Map.of());
	}

	public BaselineChatMessage withMentionColors(Map<String, String> mentionColors) {
		return new BaselineChatMessage(sourceServerId, sourceServerName, channel, user, message, sourcePlatform,
			sourceUsername, replyToNickname, replyToMessage, mentionColors);
	}
}
