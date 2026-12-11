package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.protocol.BaselineChatMessage;

/** Formats the identity details displayed when a chat user name is hovered. */
public final class ChatTooltipText {
	private static final String MISSING_USERNAME = "-";

	private ChatTooltipText() {
	}

	public static String channelOrigin(BaselineChatMessage message) {
		String platform = message.sourcePlatform();
		return "sent from " + (platform == null || platform.isBlank() ? MISSING_USERNAME : platform);
	}

	public static String forChatMessage(BaselineChatMessage message) {
		String sourceUsername = usernameOrMissing(message.sourceUsername());
		String discordUsername = isSourcePlatform(message, "Discord") ? sourceUsername : MISSING_USERNAME;
		String minecraftUsername = isSourcePlatform(message, "Minecraft") ? sourceUsername : MISSING_USERNAME;
		return forUser(message.user().displayName(), discordUsername, minecraftUsername);
	}

	public static String forMinecraftPlayer(String nickname, String minecraftUsername) {
		return forUser(nickname, MISSING_USERNAME, minecraftUsername);
	}

	public static String forUser(String nickname, String discordUsername, String minecraftUsername) {
		return "Nickname: " + usernameOrMissing(nickname)
				+ "\nDiscord: " + usernameOrMissing(discordUsername)
				+ "\nMinecraft: " + usernameOrMissing(minecraftUsername);
	}

	private static boolean isSourcePlatform(BaselineChatMessage message, String platform) {
		return platform.equalsIgnoreCase(message.sourcePlatform());
	}

	private static String usernameOrMissing(String username) {
		return username == null || username.isBlank() ? MISSING_USERNAME : username;
	}
}