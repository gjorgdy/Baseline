package eu.hexasis.baseline.client.chat;

public record ChatLinkPreview(
		String title, String description, String siteName, String imageUrl, String sourceUrl, boolean loading) {
	public ChatLinkPreview(String title, String description, String siteName, String imageUrl) {
		this(title, description, siteName, imageUrl, null, false);
	}

	public static ChatLinkPreview loading(String sourceUrl) {
		return new ChatLinkPreview("Loading preview...", null, null, null, sourceUrl, true);
	}

	public static ChatLinkPreview loadingMedia(String sourceUrl) {
		return new ChatLinkPreview("Loading media...", null, null, null, sourceUrl, true);
	}
}
