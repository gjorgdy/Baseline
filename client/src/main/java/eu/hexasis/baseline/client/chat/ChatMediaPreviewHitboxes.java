package eu.hexasis.baseline.client.chat;

import java.util.List;

public final class ChatMediaPreviewHitboxes {
	private static volatile List<ChatMediaPreviewHitbox> visibleHitboxes = List.of();

	private ChatMediaPreviewHitboxes() {
	}

	public static void replace(List<ChatMediaPreviewHitbox> hitboxes) {
		visibleHitboxes = List.copyOf(hitboxes);
	}

	public static void clear() {
		visibleHitboxes = List.of();
	}

	public static ChatImagePreview find(double mouseX, double mouseY) {
		ChatMediaPreviewHitbox hitbox = findHitbox(mouseX, mouseY);
		return hitbox == null ? null : hitbox.preview();
	}

	public static String findUrl(double mouseX, double mouseY) {
		ChatMediaPreviewHitbox hitbox = findHitbox(mouseX, mouseY);
		return hitbox == null ? null : hitbox.url();
	}

	public static ChatMediaPreviewHitbox findHitbox(double mouseX, double mouseY) {
		List<ChatMediaPreviewHitbox> currentHitboxes = visibleHitboxes;
		for (int index = currentHitboxes.size() - 1; index >= 0; index--) {
			ChatMediaPreviewHitbox hitbox = currentHitboxes.get(index);
			if (hitbox.contains(mouseX, mouseY)) {
				return hitbox;
			}
		}
		return null;
	}
}