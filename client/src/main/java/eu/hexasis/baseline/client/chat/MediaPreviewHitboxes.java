package eu.hexasis.baseline.client.chat;

import java.util.List;

public final class MediaPreviewHitboxes {
	private static volatile List<MediaPreviewHitbox> visibleHitboxes = List.of();

	private MediaPreviewHitboxes() {
	}

	public static void replace(List<MediaPreviewHitbox> hitboxes) {
		visibleHitboxes = List.copyOf(hitboxes);
	}

	public static void clear() {
		visibleHitboxes = List.of();
	}

	public static ImagePreview find(double mouseX, double mouseY) {
		MediaPreviewHitbox hitbox = findHitbox(mouseX, mouseY);
		return hitbox == null ? null : hitbox.preview();
	}

	public static String findUrl(double mouseX, double mouseY) {
		MediaPreviewHitbox hitbox = findHitbox(mouseX, mouseY);
		return hitbox == null ? null : hitbox.url();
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