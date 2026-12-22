package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmojiClickTargetTest {
	@Test
	@Tag("TestID=VCS-UT-EMJ-016")
	void clipsEmojiClickTargetsAndFindsTheirChatInputText() {
		EmojiClickTarget target = EmojiClickTarget.clipped(
				10, 20, 30, 40, 20, 30, 90, 60, ":watermelon:");

		assertEquals(":watermelon:", target.inputText());
		assertTrue(target.contains(20, 30));
		assertTrue(target.contains(39.9, 59.9));
		assertFalse(target.contains(19.9, 40));
		assertFalse(target.contains(40, 60));
		assertNull(EmojiClickTarget.clipped(10, 20, 10, 10, 30, 40, 50, 60, ":watermelon:"));

		MediaPreviewHitboxes.replaceEmojiClickTargets(List.of(target));
		try {
			assertEquals(":watermelon:", MediaPreviewHitboxes.findEmojiInputText(20, 30));
			assertNull(MediaPreviewHitboxes.findEmojiInputText(19, 30));
		} finally {
			MediaPreviewHitboxes.clear();
		}
	}
}