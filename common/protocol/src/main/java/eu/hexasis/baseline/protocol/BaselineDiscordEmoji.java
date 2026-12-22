package eu.hexasis.baseline.protocol;

import java.util.regex.Pattern;

/** A Discord guild emoji descriptor shared with connected game clients. */
public record BaselineDiscordEmoji(String name, String id, boolean animated) {
	private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{2,32}");
	private static final Pattern ID = Pattern.compile("\\d{17,20}");

	public BaselineDiscordEmoji {
		if (name == null || !NAME.matcher(name).matches() || id == null || !ID.matcher(id).matches()) {
			throw new IllegalArgumentException("Discord guild emoji name or ID is invalid");
		}
	}

	/** Returns the HTTPS CDN URL for this emoji image. */
	public String imageUrl() {
		return DiscordEmoji.imageUrl(id, animated);
	}

	/** Returns the inline marker used to relay this emoji through Baseline chat. */
	public String link() {
		return DiscordEmoji.link(name, id, animated);
	}
}