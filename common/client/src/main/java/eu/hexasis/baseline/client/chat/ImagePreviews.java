package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.client.image.ScreenshotShareState;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Finds and loads image previews from the newest chat messages. */
public final class ImagePreviews {
	private static final int MAX_MESSAGES_TO_SCAN = 40;
	private static final int MAX_CANDIDATES = 12;
	private static final Pattern CHAT_SENDER_PREFIX = Pattern.compile("\\[[^\\]\\r\\n]+] <[^>\\r\\n]+> ");

	private ImagePreviews() {
	}

	public static String standaloneUrl(String message) {
		String text = message.strip();
		List<LinkParser.Link> links = LinkParser.findLinks(text);
		if (links.size() == 1) {
			LinkParser.Link link = links.getFirst();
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
		LinkParser.Link link = LinkParser.findLinks(text).getFirst();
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
		ImageCache.request(url);
		return ImageCache.get(url) != null;
	}

	public static boolean hasFailed(String url) {
		if (!isPreviewMediaUrl(url)) {
			return false;
		}
		return ImageCache.hasFailed(url);
	}

	public static boolean isCached(String url) {
		return isPreviewMediaUrl(url) && ImageCache.contains(url);
	}

	public static ImagePreview findUrl(String url) {
		if (!isPreviewMediaUrl(url)) {
			return null;
		}
		List<LinkParser.Link> links = LinkParser.findLinks(url);
		if (links.size() != 1 || links.getFirst().start() != 0 || links.getFirst().end() != url.length()) {
			return null;
		}
		ImageCache.request(links.getFirst().target());
		ImageData image = ImageCache.get(links.getFirst().target());
		return image == null ? null : new ImagePreview(links.getFirst().target(), image);
	}

	public static ImagePreview findOpenGraphImage(String url) {
		if (url == null || url.isBlank()) {
			return null;
		}
		ImageCache.request(url);
		ImageData image = ImageCache.get(url);
		return image == null ? null : new ImagePreview(url, image);
	}

	public static boolean hasLoadedImage(String message) {
		for (LinkParser.Link link : LinkParser.findLinks(message)) {
			if (isLoaded(link.target())) {
				return true;
			}
		}
		return false;
	}

	public static List<ImagePreview> find(List<String> newestMessages, int maximumPreviews) {
		if (maximumPreviews <= 0 || newestMessages.isEmpty()) {
			return List.of();
		}
		Map<String, Path> candidates = candidates(newestMessages);

		List<ImagePreview> previews = new ArrayList<>(Math.min(maximumPreviews, candidates.size()));
		for (Map.Entry<String, Path> candidate : candidates.entrySet()) {
			String url = candidate.getKey();
			if (candidate.getValue() == null) {
				ImageCache.request(url);
			} else {
				ImageCache.requestLocal(url, candidate.getValue());
			}
			ImageData image = ImageCache.get(url);
			if (image != null) {
				previews.add(new ImagePreview(url, image));
				if (previews.size() == maximumPreviews) {
					break;
				}
			}
		}
		return List.copyOf(previews);
	}

	public static List<MediaPreviewSlot> findSlots(List<String> messages, List<String> additionalUrls) {
		Map<String, Path> candidates = candidates(messages, additionalUrls);

		List<MediaPreviewSlot> slots = new ArrayList<>(candidates.size());
		for (Map.Entry<String, Path> candidate : candidates.entrySet()) {
			String url = candidate.getKey();
			if (candidate.getValue() == null) {
				ImageCache.request(url);
			} else {
				ImageCache.requestLocal(url, candidate.getValue());
			}
			ImageData image = ImageCache.get(url);
			if (image != null) {
				slots.add(MediaPreviewSlot.loaded(new ImagePreview(url, image)));
			} else if (ImageCache.isPending(url)) {
				slots.add(MediaPreviewSlot.loading(url));
			}
		}
		return List.copyOf(slots);
	}

	public static int countSlots(List<String> messages, List<String> additionalUrls) {
		int count = 0;
		for (String url : candidates(messages, additionalUrls).keySet()) {
			if (!ImageCache.hasFailed(url)) {
				count++;
			}
		}
		return count;
	}

	private static Map<String, Path> candidates(List<String> messages, List<String> additionalUrls) {
		Set<String> linkedMediaFileNames = linkedMediaFileNames(messages, additionalUrls);
		Map<String, Path> candidates = candidates(messages, linkedMediaFileNames);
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
		return candidates(newestMessages, List.of());
	}

	private static Map<String, Path> candidates(List<String> newestMessages, Set<String> linkedMediaFileNames) {
		Map<String, Path> candidates = new LinkedHashMap<>();
		int messageCount = Math.min(MAX_MESSAGES_TO_SCAN, newestMessages.size());
		for (int index = 0; index < messageCount && candidates.size() < MAX_CANDIDATES; index++) {
			String message = newestMessages.get(index);
			String screenshotToken = ScreenshotShareState.screenshotTokenForMessage(message);
			if (screenshotToken != null && candidates.size() < MAX_CANDIDATES) {
				Path screenshot = ScreenshotShareState.screenshotForShareToken(screenshotToken);
				if (screenshot != null && !linkedMediaFileNames.contains(
						screenshot.getFileName().toString().toLowerCase(Locale.ROOT))) {
					String localUrl = localScreenshotUrl(screenshotToken, screenshot);
					candidates.putIfAbsent(localUrl, screenshot);
				}
			}
			for (LinkParser.Link link : LinkParser.findLinks(message)) {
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

	private static Set<String> linkedMediaFileNames(List<String> messages, List<String> additionalUrls) {
		Set<String> fileNames = new HashSet<>();
		for (String message : messages) {
			for (LinkParser.Link link : LinkParser.findLinks(message)) {
				addMediaFileName(fileNames, link.target());
			}
		}
		for (String url : additionalUrls) {
			addMediaFileName(fileNames, url);
		}
		return fileNames;
	}

	private static void addMediaFileName(Set<String> fileNames, String url) {
		if (!isPreviewMediaUrl(url)) {
			return;
		}
		try {
			String path = URI.create(url).getPath();
			if (path == null || path.isEmpty()) {
				return;
			}
			int lastSeparator = path.lastIndexOf('/');
			String fileName = path.substring(lastSeparator + 1);
			if (!fileName.isEmpty()) {
				fileNames.add(fileName.toLowerCase(Locale.ROOT));
			}
		} catch (IllegalArgumentException ignored) {
			return;
		}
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
