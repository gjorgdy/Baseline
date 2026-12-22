package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.protocol.DiscordEmoji;
import eu.hexasis.baseline.protocol.UnicodeEmoji;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** Finds Unicode emoji and validated Discord emoji markers in a chat input string. */
public final class EmojiInputLayout {
	private EmojiInputLayout() {
	}

	/** Returns the image-backed emoji ranges found in the supplied input text. */
	public static List<EmojiInputImage> findImages(String text) {
		if (text == null || text.isEmpty()) {
			return List.of();
		}

		List<EmojiInputImage> images = new ArrayList<>();
		boolean[] markdownRanges = new boolean[text.length()];
		findEmojiMarkers(text, images, markdownRanges);
		findUnicodeEmoji(text, images, markdownRanges);
		images.sort(Comparator.comparingInt(EmojiInputImage::start));
		return List.copyOf(images);
	}

	private static void findEmojiMarkers(
			String text, List<EmojiInputImage> images, boolean[] markdownRanges) {
		for (LinkParser.Link link : LinkParser.findLinks(text)) {
			int labelEnd = link.start() - 2;
			if (labelEnd < 0 || text.charAt(labelEnd) != ']' || text.charAt(labelEnd + 1) != '(') {
				continue;
			}
			int labelStart = text.lastIndexOf('[', labelEnd);
			if (labelStart < 0 || link.end() >= text.length() || text.charAt(link.end()) != ')') {
				continue;
			}
			String label = text.substring(labelStart + 1, labelEnd);
			if (!DiscordEmoji.isLink(label, link.target()) && !UnicodeEmoji.isLink(label, link.target())) {
				continue;
			}

			int end = link.end() + 1;
			images.add(new EmojiInputImage(labelStart, end, link.target()));
			Arrays.fill(markdownRanges, labelStart, end, true);
		}
	}

	private static void findUnicodeEmoji(
			String text, List<EmojiInputImage> images, boolean[] markdownRanges) {
		for (int index = 0; index < text.length();) {
			if (markdownRanges[index]) {
				index++;
				continue;
			}
			EmojiCompletion completion = EmojiCompletionState.matchUnicodeAt(text, index);
			if (completion == null) {
				index += Character.charCount(text.codePointAt(index));
				continue;
			}

			int end = index + completion.unicode().length();
			images.add(new EmojiInputImage(index, end, UnicodeEmoji.imageUrl(completion.unicode())));
			index = end;
		}
	}
}