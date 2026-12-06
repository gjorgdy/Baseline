package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.client.image.ScreenshotShareState;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Finds and loads image previews from the newest chat messages. */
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
		if (!isPreviewMediaUrl(url)) {
			return false;
		}
		ChatImageCache.request(url);
		return ChatImageCache.get(url) != null;
	}

	public static boolean hasFailed(String url) {
		if (!isPreviewMediaUrl(url)) {
			return false;
		}
		return ChatImageCache.hasFailed(url);
	}

	public static boolean isCached(String url) {
		return isPreviewMediaUrl(url) && ChatImageCache.contains(url);
	}

	public static ChatImagePreview findUrl(String url) {
		if (!isPreviewMediaUrl(url)) {
			return null;
		}
		List<ChatLinkParser.Link> links = ChatLinkParser.findLinks(url);
		if (links.size() != 1 || links.getFirst().start() != 0 || links.getFirst().end() != url.length()) {
			return null;
		}
		ChatImageCache.request(links.getFirst().target());
		ChatImageData image = ChatImageCache.get(links.getFirst().target());
		return image == null ? null : new ChatImagePreview(links.getFirst().target(), image);
	}

	public static ChatImagePreview findOpenGraphImage(String url) {
		if (url == null || url.isBlank()) {
			return null;
		}
		ChatImageCache.request(url);
		ChatImageData image = ChatImageCache.get(url);
		return image == null ? null : new ChatImagePreview(url, image);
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
		Map<String, Path> candidates = candidates(newestMessages);

		List<ChatImagePreview> previews = new ArrayList<>(Math.min(maximumPreviews, candidates.size()));
		for (Map.Entry<String, Path> candidate : candidates.entrySet()) {
			String url = candidate.getKey();
			if (candidate.getValue() == null) {
				ChatImageCache.request(url);
			} else {
				ChatImageCache.requestLocal(url, candidate.getValue());
			}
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

	public static List<ChatMediaPreviewSlot> findSlots(List<String> messages, List<String> additionalUrls) {
		Map<String, Path> candidates = candidates(messages, additionalUrls);

		List<ChatMediaPreviewSlot> slots = new ArrayList<>(candidates.size());
		for (Map.Entry<String, Path> candidate : candidates.entrySet()) {
			String url = candidate.getKey();
			if (candidate.getValue() == null) {
				ChatImageCache.request(url);
			} else {
				ChatImageCache.requestLocal(url, candidate.getValue());
			}
			ChatImageData image = ChatImageCache.get(url);
			if (image != null) {
				slots.add(ChatMediaPreviewSlot.loaded(new ChatImagePreview(url, image)));
			} else if (ChatImageCache.isPending(url)) {
				slots.add(ChatMediaPreviewSlot.loading(url));
			}
		}
		return List.copyOf(slots);
	}

	public static int countSlots(List<String> messages, List<String> additionalUrls) {
		int count = 0;
		for (String url : candidates(messages, additionalUrls).keySet()) {
			if (!ChatImageCache.hasFailed(url)) {
				count++;
			}
		}
		return count;
	}

	private static Map<String, Path> candidates(List<String> messages, List<String> additionalUrls) {
		Map<String, Path> candidates = candidates(messages);
		for (String url : additionalUrls) {
			if (isPreviewMediaUrl(url)) {
				candidates.putIfAbsent(url, null);
				if (candidates.size() == MAX_CANDIDATES) {
					break;
				}
			}
		}
		return candidates;
	}

	private static Map<String, Path> candidates(List<String> newestMessages) {
		Map<String, Path> candidates = new LinkedHashMap<>();
		int messageCount = Math.min(MAX_MESSAGES_TO_SCAN, newestMessages.size());
		for (int index = 0; index < messageCount && candidates.size() < MAX_CANDIDATES; index++) {
			String message = newestMessages.get(index);
			String screenshotToken = ScreenshotShareState.screenshotTokenForMessage(message);
			if (screenshotToken != null && candidates.size() < MAX_CANDIDATES) {
				Path screenshot = ScreenshotShareState.screenshotForShareToken(screenshotToken);
				if (screenshot != null) {
					String localUrl = localScreenshotUrl(screenshotToken, screenshot);
					candidates.putIfAbsent(localUrl, screenshot);
				}
			}
			for (ChatLinkParser.Link link : ChatLinkParser.findLinks(message)) {
				if (candidates.size() >= MAX_CANDIDATES) {
					break;
				}
				if (isPreviewMediaUrl(link.target())) {
					candidates.putIfAbsent(link.target(), null);
				}
				if (candidates.size() == MAX_CANDIDATES) {
					break;
				}
			}
		}
		return candidates;
	}

	private static String localScreenshotUrl(String token, Path screenshot) {
		String fileName = URLEncoder.encode(screenshot.getFileName().toString(), StandardCharsets.UTF_8);
		return "baseline-local-image:///" + token + "/" + fileName;
	}

	public static boolean isPreviewMediaUrl(String url) {
		if (url == null) {
			return false;
		}
		int end = url.length();
		int queryIndex = url.indexOf('?');
		if (queryIndex >= 0) {
			end = queryIndex;
		}
		int fragmentIndex = url.indexOf('#');
		if (fragmentIndex >= 0 && fragmentIndex < end) {
			end = fragmentIndex;
		}
		String path = url.substring(0, end).toLowerCase(java.util.Locale.ROOT);
		return path.endsWith(".png") || path.endsWith(".jpg") || path.endsWith(".jpeg")
				|| path.endsWith(".gif") || path.endsWith(".bmp") || path.endsWith(".webp")
				|| path.endsWith(".mp4");
	}

}
