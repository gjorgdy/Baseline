package eu.hexasis.baseline.discord;

import java.util.List;

record AttachmentRefreshResult(String message, List<String> mediaUrls) {
	AttachmentRefreshResult {
		mediaUrls = List.copyOf(mediaUrls);
	}
}