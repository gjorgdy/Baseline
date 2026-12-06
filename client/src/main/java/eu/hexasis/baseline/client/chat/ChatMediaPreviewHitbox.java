package eu.hexasis.baseline.client.chat;

public final class ChatMediaPreviewHitbox {
	private final int x;
	private final int y;
	private final int width;
	private final int height;
	private final ChatImagePreview preview;
	private final String url;

	public ChatMediaPreviewHitbox(int x, int y, int width, int height, ChatImagePreview preview) {
		this(x, y, width, height, preview, null);
	}

	public ChatMediaPreviewHitbox(int x, int y, int width, int height, String url) {
		this(x, y, width, height, null, java.util.Objects.requireNonNull(url, "url"));
	}

	private ChatMediaPreviewHitbox(
			int x, int y, int width, int height, ChatImagePreview preview, String url) {
		if (width < 1 || height < 1) {
			throw new IllegalArgumentException("Preview hitbox dimensions must be positive.");
		}
		if ((preview == null) == (url == null)) {
			throw new IllegalArgumentException("A preview hitbox must target either media or a URL.");
		}
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height;
		this.preview = preview;
		this.url = url;
	}

	public boolean contains(double mouseX, double mouseY) {
		return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
	}

	public ChatImagePreview preview() {
		return preview;
	}

	public String url() {
		return url;
	}
}