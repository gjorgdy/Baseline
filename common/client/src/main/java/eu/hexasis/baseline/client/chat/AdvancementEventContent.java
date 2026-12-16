package eu.hexasis.baseline.client.chat;

import java.util.Objects;

public record AdvancementEventContent(String title, String description) {
	private static final String TITLE_PREFIX = "## ";

	public static AdvancementEventContent parse(String content) {
		String eventContent = Objects.requireNonNullElse(content, "");
		int descriptionStart = eventContent.indexOf('\n');
		String title = eventContent.startsWith(TITLE_PREFIX)
				? eventContent.substring(TITLE_PREFIX.length(),
						descriptionStart < 0 ? eventContent.length() : descriptionStart)
				: descriptionStart < 0 ? eventContent : eventContent.substring(0, descriptionStart);
		String description = descriptionStart < 0 ? "" : eventContent.substring(descriptionStart + 1);
		return new AdvancementEventContent(title, description);
	}
}