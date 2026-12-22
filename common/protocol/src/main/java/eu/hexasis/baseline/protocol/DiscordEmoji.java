package eu.hexasis.baseline.protocol;

import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Builds and validates readable Discord emoji links carried in chat messages. */
public final class DiscordEmoji {
	private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{2,32}");
	private static final Pattern ID = Pattern.compile("\\d{17,20}");
	private static final Pattern LABEL = Pattern.compile(":[A-Za-z0-9_]{2,32}:");
	private static final Pattern IMAGE_PATH = Pattern.compile("/emojis/(\\d{17,20})\\.(gif|png|webp)",
			Pattern.CASE_INSENSITIVE);
	private static final Pattern CHAT_SENDER_PREFIX = Pattern.compile("\\[[^\\]\\r\\n]+] <[^>\\r\\n]+> ");

	private DiscordEmoji() {
	}

	/** Returns a markdown link whose visible label remains understandable without emoji rendering. */
	public static String link(String name, String id, boolean animated) {
		if (name == null || !NAME.matcher(name).matches() || id == null || !ID.matcher(id).matches()) {
			throw new IllegalArgumentException("Discord emoji name or ID is invalid");
		}
		return "[:" + name + ":](" + imageUrl(id, animated) + ")";
	}

	/** Returns a CDN image URL for a validated Discord emoji ID. */
	public static String imageUrl(String id, boolean animated) {
		if (id == null || !ID.matcher(id).matches()) {
			throw new IllegalArgumentException("Discord emoji ID is invalid");
		}
		String extension = animated ? "gif" : "png";
		return "https://cdn.discordapp.com/emojis/" + id + "." + extension + "?size=64";
	}

	/** Returns whether the URL is a direct image from Discord's custom emoji CDN. */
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

	/** Returns the Discord emoji ID from a validated CDN image URL, or null if the URL is not an emoji image. */
	public static String idFromImageUrl(String url) {
		if (!isImageUrl(url)) {
			return null;
		}
		Matcher imagePath = IMAGE_PATH.matcher(URI.create(url).getRawPath());
		return imagePath.matches() ? imagePath.group(1) : null;
	}

	/** Returns whether a readable emoji label points to a direct Discord emoji image. */
	public static boolean isLink(String label, String url) {
		return label != null && LABEL.matcher(label).matches() && isImageUrl(url);
	}

	/**
	 * Returns a native Discord emoji mention for a validated inline emoji marker, or {@code null} if invalid.
	 */
	public static String discordMention(String label, String url) {
		if (!isLink(label, url)) {
			return null;
		}
		Matcher nameMatcher = LABEL.matcher(label);
		Matcher imagePath = IMAGE_PATH.matcher(URI.create(url).getRawPath());
		if (!nameMatcher.matches() || !imagePath.matches()) {
			return null;
		}
		String name = label.substring(1, label.length() - 1);
		String animatedPrefix = imagePath.group(2).equalsIgnoreCase("gif") ? "a" : "";
		return "<" + animatedPrefix + ":" + name + ":" + imagePath.group(1) + ">";
	}

	/** Returns whether a chat component contains only its sender prefix and one emoji link. */
	public static boolean isOnlyEmojiMessage(String message, int emojiStart, int emojiEnd) {
		if (message == null || emojiStart < 0 || emojiEnd < emojiStart || emojiEnd > message.length()) {
			return false;
		}
		return CHAT_SENDER_PREFIX.matcher(message.substring(0, emojiStart)).matches()
				&& message.substring(emojiEnd).isBlank();
	}
}