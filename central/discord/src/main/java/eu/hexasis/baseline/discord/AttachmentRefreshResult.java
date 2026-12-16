package eu.hexasis.baseline.discord;

import java.util.List;

record AttachmentRefreshResult(String message, List<MediaLink> mediaLinks) {
	AttachmentRefreshResult {
		mediaLinks = List.copyOf(mediaLinks);
	}
}