package eu.hexasis.baseline.client.chat;

public final class MediaPreviewHoverTarget {
	private final int x;
	private final int y;
	private final int width;
	private final int height;
	private final String hoverText;

	private MediaPreviewHoverTarget(int x, int y, int width, int height, String hoverText) {
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height;
		this.hoverText = hoverText;
	}

	public static MediaPreviewHoverTarget clippedEmojiImage(
			int x, int y, int width, int height,
			int clipLeft, int clipTop, int clipRight, int clipBottom, String url) {
		String hoverText = EmojiRenderLayout.hoverTextForImageUrl(url);
		if (hoverText == null) {
			return null;
		}
		int left = Math.max(x, clipLeft);
		int top = Math.max(y, clipTop);
		int right = Math.min(x + width, clipRight);
		int bottom = Math.min(y + height, clipBottom);
		return right <= left || bottom <= top
				? null : new MediaPreviewHoverTarget(left, top, right - left, bottom - top, hoverText);
	}

	public boolean contains(double mouseX, double mouseY) {
		return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
	}

	public String hoverText() {
		return hoverText;
	}
}