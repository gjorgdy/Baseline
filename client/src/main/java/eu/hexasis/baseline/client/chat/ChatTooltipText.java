package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.protocol.BaselineChatMessage;

/** Formats the identity details displayed when a chat user name is hovered. */
public final class ChatTooltipText {
	private static final String MISSING_VALUE = "-";

	private ChatTooltipText() {
	}

	public static String channelOrigin(BaselineChatMessage message) {
		String sourceName = message.sourceServerName();
		if (sourceName == null || sourceName.isBlank()) {
			sourceName = message.sourcePlatform();
		}
		return "sent from " + (sourceName == null || sourceName.isBlank() ? MISSING_VALUE : sourceName);
	}

	public static String privateMessageOrigin(String sourceServerName) {
		return "sent from " + (sourceServerName == null || sourceServerName.isBlank()
				? "Minecraft" : sourceServerName);
	}

	public static String forChatMessage(BaselineChatMessage message) {
		String discordUsername = isSourcePlatform(message, "Discord") ? message.sourceUsername() : null;
		String minecraftUsername = isSourcePlatform(message, "Minecraft") ? message.sourceUsername() : null;
		return forUser(message.user().displayName(), discordUsername, minecraftUsername);
	}

	public static String forMinecraftPlayer(String nickname, String minecraftUsername) {
		return forUser(nickname, null, minecraftUsername);
	}

	public static String forUser(String nickname, String discordUsername, String minecraftUsername) {
		StringBuilder tooltip = new StringBuilder(usernameOrMissing(nickname));
		appendUsernameLine(tooltip, "Discord", discordUsername);
		appendUsernameLine(tooltip, "Minecraft", minecraftUsername);
		return tooltip.toString();
	}

	private static boolean isSourcePlatform(BaselineChatMessage message, String platform) {
		return platform.equalsIgnoreCase(message.sourcePlatform());
	}

	private static String usernameOrMissing(String username) {
		return username == null || username.isBlank() ? MISSING_VALUE : username;
	}

	private static void appendUsernameLine(StringBuilder tooltip, String platform, String username) {
		if (username != null && !username.isBlank()) {
			tooltip.append("\n").append(platform).append(": ").append(username);
		}
	}
}