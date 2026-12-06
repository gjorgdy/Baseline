package eu.hexasis.baseline.discord;

import java.util.List;

record DiscordAttachmentRefreshResult(String message, List<String> mediaUrls) {
	DiscordAttachmentRefreshResult {
		mediaUrls = List.copyOf(mediaUrls);
	}
}