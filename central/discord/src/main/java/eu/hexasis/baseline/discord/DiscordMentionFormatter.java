package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineMentionTags;
import eu.hexasis.baseline.protocol.BaselineUser;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class DiscordMentionFormatter {
	private static final Pattern DISCORD_USER_MENTION = Pattern.compile("<@!?([0-9]{17,20})>");

	private DiscordMentionFormatter() {
	}

	static List<String> discordUserIds(String rawContent) {
		List<String> userIds = new ArrayList<>();
		Matcher mentions = DISCORD_USER_MENTION.matcher(rawContent);
		while (mentions.find()) {
			userIds.add(mentions.group(1));
		}
		return List.copyOf(userIds);
	}

	static String toBaselineMentions(
			String displayContent,
			String rawContent,
			Map<String, String> visibleNames,
			Map<String, String> baselineNames) {
		StringBuilder converted = new StringBuilder(displayContent);
		int searchFrom = 0;
		for (String discordId : discordUserIds(rawContent)) {
			String visibleName = visibleNames.get(discordId);
			String baselineName = baselineNames.get(discordId);
			if (visibleName == null || baselineName == null || baselineName.isBlank()) {
				continue;
			}
			String visibleTag = "@" + visibleName;
			int start = converted.indexOf(visibleTag, searchFrom);
			if (start < 0) {
				continue;
			}
			String baselineTag = "@" + baselineName;
			converted.replace(start, start + visibleTag.length(), baselineTag);
			searchFrom = start + baselineTag.length();
		}
		return converted.toString();
	}

	static String toDiscordMentions(String message, Collection<BaselineUser> users) {
		Matcher rawMentions = DISCORD_USER_MENTION.matcher(message);
		String safeMessage = rawMentions.replaceAll("<@\u200B$1>");
		safeMessage = suppressUnlinkedMentionSyntax(safeMessage, users);
		return BaselineMentionTags.replaceTags(safeMessage, users,
				user -> "<@" + user.links().get("discord") + ">");
	}

	private static String suppressUnlinkedMentionSyntax(String message, Collection<BaselineUser> users) {
		StringBuilder safeMessage = new StringBuilder(message.length());
		for (int index = 0; index < message.length();) {
			if (message.charAt(index) != '@'
					|| index > 0 && isNameCharacter(message.charAt(index - 1))
					|| index + 1 == message.length()
					|| !isNameCharacter(message.charAt(index + 1))) {
				safeMessage.append(message.charAt(index++));
				continue;
			}
			BaselineUser linkedUser = BaselineMentionTags.findAt(message, index, users);
			if (linkedUser != null) {
				int end = index + linkedUser.displayName().length() + 1;
				safeMessage.append(message, index, end);
				index = end;
				continue;
			}
			safeMessage.append("@\u200B");
			index++;
		}
		return safeMessage.toString();
	}

	private static boolean isNameCharacter(char character) {
		return Character.isLetterOrDigit(character) || character == '_';
	}
}