package eu.hexasis.baseline.client.chat;

import java.util.List;

public final class MediaPreviewHitboxes {
	private static volatile List<MediaPreviewHitbox> visibleHitboxes = List.of();
	private static volatile List<EmojiClickTarget> visibleEmojiClickTargets = List.of();
	private static volatile List<MediaPreviewHoverTarget> visibleHoverTargets = List.of();

	private MediaPreviewHitboxes() {
	}

	public static void replace(List<MediaPreviewHitbox> hitboxes) {
		visibleHitboxes = List.copyOf(hitboxes);
	}

	public static void clear() {
		visibleHitboxes = List.of();
		visibleEmojiClickTargets = List.of();
		visibleHoverTargets = List.of();
	}

	public static void replaceEmojiClickTargets(List<EmojiClickTarget> clickTargets) {
		visibleEmojiClickTargets = List.copyOf(clickTargets);
	}

	public static String findEmojiInputText(double mouseX, double mouseY) {
		List<EmojiClickTarget> currentClickTargets = visibleEmojiClickTargets;
		for (int index = currentClickTargets.size() - 1; index >= 0; index--) {
			EmojiClickTarget target = currentClickTargets.get(index);
			if (target.contains(mouseX, mouseY)) {
				return target.inputText();
			}
		}
		return null;
	}

	public static void replaceHoverTargets(List<MediaPreviewHoverTarget> hoverTargets) {
		visibleHoverTargets = List.copyOf(hoverTargets);
	}

	public static String findHoverText(double mouseX, double mouseY) {
		List<MediaPreviewHoverTarget> currentHoverTargets = visibleHoverTargets;
		for (int index = currentHoverTargets.size() - 1; index >= 0; index--) {
			MediaPreviewHoverTarget target = currentHoverTargets.get(index);
			if (target.contains(mouseX, mouseY)) {
				return target.hoverText();
			}
		}
		return null;
	}

	public static ImagePreview find(double mouseX, double mouseY) {
		MediaPreviewHitbox hitbox = findHitbox(mouseX, mouseY);
		return hitbox == null ? null : hitbox.preview();
	}

	public static String findUrl(double mouseX, double mouseY) {
		MediaPreviewHitbox hitbox = findHitbox(mouseX, mouseY);
		return hitbox == null ? null : hitbox.url();
	}

	public static MediaPreviewHitbox clippedUrlHitbox(
			int x, int y, int width, int height,
			int clipLeft, int clipTop, int clipRight, int clipBottom, String url) {
		if (url == null) {
			return null;
		}
		int left = Math.max(x, clipLeft);
		int top = Math.max(y, clipTop);
		int right = Math.min(x + width, clipRight);
		int bottom = Math.min(y + height, clipBottom);
		return right <= left || bottom <= top
				? null : new MediaPreviewHitbox(left, top, right - left, bottom - top, url);
	}

	public static MediaPreviewHitbox findHitbox(double mouseX, double mouseY) {
		List<MediaPreviewHitbox> currentHitboxes = visibleHitboxes;
		for (int index = currentHitboxes.size() - 1; index >= 0; index--) {
			MediaPreviewHitbox hitbox = currentHitboxes.get(index);
			if (hitbox.contains(mouseX, mouseY)) {
				return hitbox;
			}
		}
		return null;
	}
}