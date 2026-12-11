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
		return BaselineMentionTags.replaceTags(safeMessage, users,
				user -> "<@" + user.links().get("discord") + ">");
	}
}