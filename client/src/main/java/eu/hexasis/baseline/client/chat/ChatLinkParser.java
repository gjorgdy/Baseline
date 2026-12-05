package eu.hexasis.baseline.client.chat;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds safe HTTP(S) links in plain chat text. */
public final class ChatLinkParser {
	private static final Pattern LINK_PATTERN = Pattern.compile("(?i)\\b(?:https?://|www\\.)[^\\s<>]+");

	private ChatLinkParser() {
	}

	public static List<Link> findLinks(String text) {
		List<Link> links = new ArrayList<>();
		Matcher matcher = LINK_PATTERN.matcher(text);
		while (matcher.find()) {
			int end = trimTrailingPunctuation(text, matcher.start(), matcher.end());
			if (end <= matcher.start()) {
				continue;
			}
			String displayed = text.substring(matcher.start(), end);
			String target = displayed.regionMatches(true, 0, "www.", 0, 4)
					? "https://" + displayed : displayed;
			if (isHttpUrl(target)) {
				links.add(new Link(matcher.start(), end, target));
			}
		}
		return List.copyOf(links);
	}

	private static int trimTrailingPunctuation(String text, int start, int end) {
		while (end > start) {
			char last = text.charAt(end - 1);
			if (".,!?;:".indexOf(last) >= 0) {
				end--;
			} else if (last == ')' && unmatchedClosing(text, start, end, '(', ')')) {
				end--;
			} else if (last == ']' && unmatchedClosing(text, start, end, '[', ']')) {
				end--;
			} else if (last == '}' && unmatchedClosing(text, start, end, '{', '}')) {
				end--;
			} else {
				break;
			}
		}
		return end;
	}

	private static boolean unmatchedClosing(String text, int start, int end, char opening, char closing) {
		int depth = 0;
		for (int index = start; index < end; index++) {
			char current = text.charAt(index);
			if (current == opening) {
				depth++;
			} else if (current == closing) {
				depth--;
			}
		}
		return depth < 0;
	}

	private static boolean isHttpUrl(String value) {
		try {
			URI uri = new URI(value);
			return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
					&& uri.getHost() != null;
		} catch (URISyntaxException e) {
			return false;
		}
	}

	public record Link(int start, int end, String target) {
	}
}
