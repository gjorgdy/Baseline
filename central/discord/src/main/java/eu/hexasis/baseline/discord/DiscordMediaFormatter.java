package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.DiscordEmoji;
import eu.hexasis.baseline.protocol.DiscordSticker;
import eu.hexasis.baseline.protocol.UnicodeEmoji;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Converts validated Baseline emoji and sticker markers into Discord-friendly message content. */
final class DiscordMediaFormatter {
	private static final Pattern MEDIA_LINK = Pattern.compile(
			"(?<label>\\[:[A-Za-z0-9_+-]{1,64}:\\]|\\[\\[sticker_[a-z0-9]+(?:_[a-z0-9]+)*\\]\\])"
					+ "\\(<?(?<url>https://[^\\s)>]+)>?\\)");

	private DiscordMediaFormatter() {
	}

	static String toDiscordChatContent(String message) {
		Matcher markers = MEDIA_LINK.matcher(message);
		StringBuilder converted = new StringBuilder(message.length());
		int copiedThrough = 0;
		boolean changed = false;
		while (markers.find()) {
			if (isEscaped(message, markers.start()) || isInsideCodeSpan(message, markers.start())) {
				continue;
			}
			String markerLabel = markers.group("label");
			String label = markerLabel.substring(1, markerLabel.length() - 1);
			String url = markers.group("url");
			String replacement = DiscordEmoji.discordMention(label, url);
			if (replacement == null) {
				replacement = UnicodeEmoji.unicodeFromImageLink(label, url);
			}
			if (replacement == null) {
				replacement = DiscordSticker.discordImageLink(label, url);
			}
			if (replacement == null) {
				continue;
			}
			converted.append(message, copiedThrough, markers.start()).append(replacement);
			copiedThrough = markers.end();
			changed = true;
		}
		if (!changed) {
			return message;
		}
		return converted.append(message, copiedThrough, message.length()).toString();
	}

	private static boolean isEscaped(String text, int index) {
		int slashCount = 0;
		for (int cursor = index - 1; cursor >= 0 && text.charAt(cursor) == '\\'; cursor--) {
			slashCount++;
		}
		return slashCount % 2 == 1;
	}

	private static boolean isInsideCodeSpan(String text, int end) {
		int codeDelimiterLength = 0;
		for (int index = 0; index < end; index++) {
			char current = text.charAt(index);
			if (current == '\\') {
				index++;
				continue;
			}
			if (current != '`') {
				continue;
			}
			int runEnd = index + 1;
			while (runEnd < end && text.charAt(runEnd) == '`') {
				runEnd++;
			}
			int runLength = runEnd - index;
			if (codeDelimiterLength == 0) {
				codeDelimiterLength = runLength;
			} else if (runLength == codeDelimiterLength) {
				codeDelimiterLength = 0;
			}
			index = runEnd - 1;
		}
		return codeDelimiterLength != 0;
	}
}