package eu.hexasis.baseline.client.chat;

public final class ChatMediaPreviewHitbox {
	private final int x;
	private final int y;
	private final int width;
	private final int height;
	private final ChatImagePreview preview;

	public ChatMediaPreviewHitbox(int x, int y, int width, int height, ChatImagePreview preview) {
		if (width < 1 || height < 1) {
			throw new IllegalArgumentException("Preview hitbox dimensions must be positive.");
		}
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height;
		this.preview = java.util.Objects.requireNonNull(preview, "preview");
	}

	public boolean contains(double mouseX, double mouseY) {
		return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
	}

	public ChatImagePreview preview() {
		return preview;
	}
}