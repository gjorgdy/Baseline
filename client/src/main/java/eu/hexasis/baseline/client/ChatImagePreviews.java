package eu.hexasis.baseline.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Finds and loads direct image links from the newest chat messages. */
public final class ChatImagePreviews {
	private static final int MAX_MESSAGES_TO_SCAN = 40;
	private static final int MAX_CANDIDATES = 12;
	private static final Pattern CHAT_SENDER_PREFIX = Pattern.compile("\\[[^\\]\\r\\n]+] <[^>\\r\\n]+> ");

	private ChatImagePreviews() {
	}

	public static String standaloneUrl(String message) {
		String text = message.strip();
		List<ChatLinkParser.Link> links = ChatLinkParser.findLinks(text);
		if (links.size() == 1) {
			ChatLinkParser.Link link = links.getFirst();
			String prefix = text.substring(0, link.start());
			if (link.end() == text.length()
					&& (prefix.isEmpty() || CHAT_SENDER_PREFIX.matcher(prefix).matches())) {
				return link.target();
			}
		}
		return null;
	}

	public static String standalonePrefix(String message) {
		if (standaloneUrl(message) == null) {
			return "";
		}
		String text = message.strip();
		ChatLinkParser.Link link = ChatLinkParser.findLinks(text).getFirst();
		return text.substring(0, link.start());
	}

	public static String standalonePrefix(String message, String linkedText) {
		String text = message.stripTrailing();
		if (linkedText == null || linkedText.isEmpty() || !text.endsWith(linkedText)) {
			return null;
		}
		String prefix = text.substring(0, text.length() - linkedText.length());
		return prefix.isEmpty() || CHAT_SENDER_PREFIX.matcher(prefix).matches() ? prefix : null;
	}

	public static boolean isLoaded(String url) {
		ChatImageCache.request(url);
		return ChatImageCache.get(url) != null;
	}

	public static boolean hasFailed(String url) {
		ChatImageCache.request(url);
		return ChatImageCache.hasFailed(url);
	}

	public static ChatImagePreview findUrl(String url) {
		List<ChatLinkParser.Link> links = ChatLinkParser.findLinks(url);
		if (links.size() != 1 || links.getFirst().start() != 0 || links.getFirst().end() != url.length()) {
			return null;
		}
		ChatImageCache.request(links.getFirst().target());
		ChatImageData image = ChatImageCache.get(links.getFirst().target());
		return image == null ? null : new ChatImagePreview(links.getFirst().target(), image);
	}

	public static boolean hasLoadedImage(String message) {
		for (ChatLinkParser.Link link : ChatLinkParser.findLinks(message)) {
			if (isLoaded(link.target())) {
				return true;
			}
		}
		return false;
	}

	public static List<ChatImagePreview> find(List<String> newestMessages, int maximumPreviews) {
		if (maximumPreviews <= 0 || newestMessages.isEmpty()) {
			return List.of();
		}
		LinkedHashSet<String> candidates = new LinkedHashSet<>();
		int messageCount = Math.min(MAX_MESSAGES_TO_SCAN, newestMessages.size());
		for (int index = 0; index < messageCount && candidates.size() < MAX_CANDIDATES; index++) {
			for (ChatLinkParser.Link link : ChatLinkParser.findLinks(newestMessages.get(index))) {
				candidates.add(link.target());
				if (candidates.size() == MAX_CANDIDATES) {
					break;
				}
			}
		}

		List<ChatImagePreview> previews = new ArrayList<>(Math.min(maximumPreviews, candidates.size()));
		for (String url : candidates) {
			ChatImageCache.request(url);
			ChatImageData image = ChatImageCache.get(url);
			if (image != null) {
				previews.add(new ChatImagePreview(url, image));
				if (previews.size() == maximumPreviews) {
					break;
				}
			}
		}
		return List.copyOf(previews);
	}

}
