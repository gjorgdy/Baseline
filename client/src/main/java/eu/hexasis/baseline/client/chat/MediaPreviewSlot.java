package eu.hexasis.baseline.client.chat;

import java.util.Objects;

public record MediaPreviewSlot(String url, ImagePreview preview, boolean loading) {
	public MediaPreviewSlot {
		Objects.requireNonNull(url, "url");
		if (loading == (preview != null) || (preview != null && !url.equals(preview.url()))) {
			throw new IllegalArgumentException("A media preview slot must contain either a loading URL or its preview.");
		}
	}

	public static MediaPreviewSlot loading(String url) {
		return new MediaPreviewSlot(url, null, true);
	}

	public static MediaPreviewSlot loaded(ImagePreview preview) {
		Objects.requireNonNull(preview, "preview");
		return new MediaPreviewSlot(preview.url(), preview, false);
	}
}