package eu.hexasis.baseline.client.chat;

public final class MediaPreviewHitbox {
	private final int x;
	private final int y;
	private final int width;
	private final int height;
	private final ImagePreview preview;
	private final String url;

	public MediaPreviewHitbox(int x, int y, int width, int height, ImagePreview preview) {
		this(x, y, width, height, preview, null);
	}

	public MediaPreviewHitbox(int x, int y, int width, int height, String url) {
		this(x, y, width, height, null, java.util.Objects.requireNonNull(url, "url"));
	}

	private MediaPreviewHitbox(
			int x, int y, int width, int height, ImagePreview preview, String url) {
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

	public ImagePreview preview() {
		return preview;
	}

	public String url() {
		return url;
	}
}