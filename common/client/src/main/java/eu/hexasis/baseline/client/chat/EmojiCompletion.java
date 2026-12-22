package eu.hexasis.baseline.client.chat;

/** A Unicode emoji and the shortcode used to select it in chat. */
public record EmojiCompletion(String alias, String unicode) {
	public EmojiCompletion {
		if (alias == null || alias.isBlank() || alias.indexOf(':') >= 0) {
			throw new IllegalArgumentException("Emoji alias must be a non-blank name without colons");
		}
		if (unicode == null || unicode.isEmpty()) {
			throw new IllegalArgumentException("Emoji Unicode value must not be empty");
		}
	}

	/** Returns the colon-delimited shortcode for this emoji. */
	public String shortcode() {
		return ":" + alias + ":";
	}
}