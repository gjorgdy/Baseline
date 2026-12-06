package eu.hexasis.baseline.client.chat;

import java.util.Objects;

public record ChatMediaPreviewSlot(String url, ChatImagePreview preview, boolean loading) {
	public ChatMediaPreviewSlot {
		Objects.requireNonNull(url, "url");
		if (loading == (preview != null) || (preview != null && !url.equals(preview.url()))) {
			throw new IllegalArgumentException("A media preview slot must contain either a loading URL or its preview.");
		}
	}

	public static ChatMediaPreviewSlot loading(String url) {
		return new ChatMediaPreviewSlot(url, null, true);
	}

	public static ChatMediaPreviewSlot loaded(ChatImagePreview preview) {
		Objects.requireNonNull(preview, "preview");
		return new ChatMediaPreviewSlot(preview.url(), preview, false);
	}
}