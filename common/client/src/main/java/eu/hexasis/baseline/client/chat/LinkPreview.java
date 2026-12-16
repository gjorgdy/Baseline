package eu.hexasis.baseline.client.chat;

public record LinkPreview(
		String title, String description, String siteName, String imageUrl, String sourceUrl, boolean loading) {
	public LinkPreview(String title, String description, String siteName, String imageUrl) {
		this(title, description, siteName, imageUrl, null, false);
	}

	public static LinkPreview loading(String sourceUrl) {
		return new LinkPreview("Loading preview...", null, null, null, sourceUrl, true);
	}

	public static LinkPreview loadingMedia(String sourceUrl) {
		return new LinkPreview("Loading media...", null, null, null, sourceUrl, true);
	}
}
