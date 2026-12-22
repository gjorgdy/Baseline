package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.protocol.DiscordEmoji;
import eu.hexasis.baseline.protocol.UnicodeEmoji;

/** An emoji and the shortcode used to select it in chat. */
public record EmojiCompletion(String alias, String unicode, String imageUrl) {
	public EmojiCompletion(String alias, String unicode) {
		this(alias, unicode, null);
	}

	public EmojiCompletion {
		if (alias == null || alias.isBlank() || alias.indexOf(':') >= 0) {
			throw new IllegalArgumentException("Emoji alias must be a non-blank name without colons");
		}
		if ((unicode == null || unicode.isEmpty()) && imageUrl == null) {
			throw new IllegalArgumentException("Emoji must provide Unicode text or an image URL");
		}
		if (imageUrl != null && !DiscordEmoji.isImageUrl(imageUrl) && !UnicodeEmoji.isImageUrl(imageUrl)) {
			throw new IllegalArgumentException("Emoji image URL is invalid");
		}
	}

	/** Returns the colon-delimited shortcode for this emoji. */
	public String shortcode() {
		return ":" + alias + ":";
	}

	/** Returns the text shown before the shortcode in the native suggestion list. */
	public String suggestionIcon() {
		return imageUrl != null || unicode == null || unicode.isEmpty() ? "" : unicode;
	}

	/** Returns the replacement text, preserving custom emoji as a validated image marker. */
	public String replacementText() {
		return imageUrl == null || UnicodeEmoji.isImageUrl(imageUrl)
				? unicode : "[" + shortcode() + "](" + imageUrl + ")";
	}
}