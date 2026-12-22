package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.protocol.UnicodeEmoji;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MediaPreviewHoverTargetTest {
	@Test
	@Tag("TestID=VCS-UT-EMJ-008")
	void exposesShortcodeOnlyWithinClippedLargeEmojiBounds() {
		String emojiUrl = UnicodeEmoji.imageUrl("🍉");
		MediaPreviewHoverTarget target = MediaPreviewHoverTarget.clippedEmojiImage(
				10, 20, 40, 40, 15, 25, 45, 55, emojiUrl);

		assertEquals(":watermelon:", target.hoverText());
		assertTrue(target.contains(15, 25));
		assertTrue(target.contains(44.9, 54.9));
		assertFalse(target.contains(14.9, 30));
		assertFalse(target.contains(45, 30));
		MediaPreviewHitboxes.replaceHoverTargets(List.of(target));
		try {
			assertEquals(":watermelon:", MediaPreviewHitboxes.findHoverText(20, 30));
			assertNull(MediaPreviewHitboxes.findHoverText(14, 30));
		} finally {
			MediaPreviewHitboxes.clear();
		}
		assertNull(MediaPreviewHoverTarget.clippedEmojiImage(
				10, 20, 40, 40, 0, 0, 100, 100, "https://example.com/image.png"));
		assertNull(MediaPreviewHoverTarget.clippedEmojiImage(
				10, 20, 40, 40, 50, 50, 60, 60, emojiUrl));
	}
}