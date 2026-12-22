package eu.hexasis.baseline.client.chat;

import java.util.Objects;

public record EmojiClickTarget(int x, int y, int width, int height, String inputText) {
	public EmojiClickTarget {
		if (width < 1 || height < 1) {
			throw new IllegalArgumentException("Emoji click target dimensions must be positive.");
		}
		Objects.requireNonNull(inputText, "inputText");
	}

	public boolean contains(double mouseX, double mouseY) {
		return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
	}

	public static EmojiClickTarget clipped(
			int x, int y, int width, int height,
			int clipLeft, int clipTop, int clipRight, int clipBottom, String inputText) {
		if (inputText == null) {
			return null;
		}
		int left = Math.max(x, clipLeft);
		int top = Math.max(y, clipTop);
		int right = Math.min(x + width, clipRight);
		int bottom = Math.min(y + height, clipBottom);
		return right <= left || bottom <= top
				? null : new EmojiClickTarget(left, top, right - left, bottom - top, inputText);
	}
}