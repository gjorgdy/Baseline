package eu.hexasis.baseline.protocol;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Builds and validates readable Discord sticker links carried in chat messages. */
public final class DiscordSticker {
	private static final Pattern NAME = Pattern.compile("[a-z0-9]+(?:_[a-z0-9]+)*");
	private static final Pattern NAME_SEPARATOR = Pattern.compile("[^a-z0-9]+");
	private static final Pattern ID = Pattern.compile("\\d{17,20}");
	private static final Pattern IMAGE_PATH = Pattern.compile("/stickers/(\\d{17,20})\\.(?:gif|png)",
			Pattern.CASE_INSENSITIVE);
	private static final Pattern LABEL = Pattern.compile("\\[sticker_([a-z0-9]+(?:_[a-z0-9]+)*)]");
	private static final Pattern CHAT_SENDER_PREFIX = Pattern.compile("\\[[^\\]\\r\\n]+] <[^>\\r\\n]+> ");

	private DiscordSticker() {
	}

	/** Returns a lower-snake-case sticker name suitable for a readable chat marker. */
	public static String normalizeName(String name) {
		if (name == null || name.isBlank()) {
			return "sticker";
		}
		String normalized = NAME_SEPARATOR.matcher(name.strip().toLowerCase(Locale.ROOT)).replaceAll("_");
		normalized = normalized.replaceAll("^_+|_+$", "");
		return normalized.isEmpty() ? "sticker" : normalized;
	}

	/** Returns a markdown link whose visible label remains understandable without sticker rendering. */
	public static String link(String name, String id, boolean animated) {
		if (id == null || !ID.matcher(id).matches()) {
			throw new IllegalArgumentException("Discord sticker ID is invalid");
		}
		String normalizedName = normalizeName(name);
		if (!NAME.matcher(normalizedName).matches()) {
			throw new IllegalArgumentException("Discord sticker name is invalid");
		}
		String extension = animated ? "gif" : "png";
		return "[[sticker_" + normalizedName + "]]"
				+ "(https://cdn.discordapp.com/stickers/" + id + "." + extension + "?size=256)";
	}

	/** Returns whether the URL is a direct image from Discord's custom sticker CDN. */
	public static boolean isImageUrl(String url) {
		if (url == null || url.isBlank()) {
			return false;
		}
		try {
			URI uri = URI.create(url);
			return "https".equalsIgnoreCase(uri.getScheme())
					&& uri.getHost() != null
					&& uri.getHost().equalsIgnoreCase("cdn.discordapp.com")
					&& uri.getUserInfo() == null
					&& (uri.getPort() == -1 || uri.getPort() == 443)
					&& uri.getRawFragment() == null
					&& uri.getRawPath() != null
					&& IMAGE_PATH.matcher(uri.getRawPath()).matches();
		} catch (IllegalArgumentException exception) {
			return false;
		}
	}

	/** Returns whether a readable sticker label points to a direct Discord sticker image. */
	public static boolean isLink(String label, String url) {
		return label != null && LABEL.matcher(label).matches() && isImageUrl(url);
	}

	/** Returns a readable Discord image link for a validated inline sticker marker, or {@code null} if invalid. */
	public static String discordImageLink(String label, String url) {
		if (!isLink(label, url)) {
			return null;
		}
		Matcher nameMatcher = LABEL.matcher(label);
		if (!nameMatcher.matches()) {
			return null;
		}
		String readableName = nameMatcher.group(1).replace('_', ' ');
		return "[Sticker: " + readableName + "] " + url;
	}

	/** Returns whether a chat component contains only its sender prefix and one sticker link. */
	public static boolean isOnlyStickerMessage(String message, int stickerStart, int stickerEnd) {
		if (message == null || stickerStart < 0 || stickerEnd < stickerStart || stickerEnd > message.length()) {
			return false;
		}
		return CHAT_SENDER_PREFIX.matcher(message.substring(0, stickerStart)).matches()
				&& message.substring(stickerEnd).isBlank();
	}
}