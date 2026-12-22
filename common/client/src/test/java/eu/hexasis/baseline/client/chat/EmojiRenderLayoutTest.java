package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.protocol.DiscordEmoji;
import eu.hexasis.baseline.protocol.UnicodeEmoji;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class EmojiRenderLayoutTest {
	@Test
	@Tag("TestID=VCS-UT-EMJ-005")
	void shrinksInlineEmojisAndLimitsStandaloneEmojiToThreeChatLines() {
		String discordEmojiUrl = DiscordEmoji.imageUrl("123456789012345678", false);
		String unicodeEmojiUrl = UnicodeEmoji.imageUrl("💀");
		String stickerUrl = "https://cdn.discordapp.com/stickers/123456789012345678.png?size=256";

		assertTrue(EmojiRenderLayout.isEmojiImageUrl(discordEmojiUrl));
		assertTrue(EmojiRenderLayout.isEmojiImageUrl(unicodeEmojiUrl));
		assertFalse(EmojiRenderLayout.isEmojiImageUrl(stickerUrl));
		assertEquals(8, EmojiRenderLayout.inlineImageSize(12, discordEmojiUrl));
		assertEquals(8, EmojiRenderLayout.inlineImageSize(12, unicodeEmojiUrl));
		assertEquals(12, EmojiRenderLayout.inlineImageSize(12, stickerUrl));
		assertEquals(3, EmojiRenderLayout.reservedChatLines(1, 12, true));
		assertEquals(12, EmojiRenderLayout.reservedChatLines(1, 12, false));
		assertEquals(24, EmojiRenderLayout.reservedChatLines(2, 12, true));
		assertEquals(3, EmojiRenderLayout.slotChatLines(0, 12, true));
		assertEquals(12, EmojiRenderLayout.slotChatLines(1, 12, true));
		assertEquals(27, EmojiRenderLayout.maximumImageHeight(9, 100, true));
		assertEquals(100, EmojiRenderLayout.maximumImageHeight(9, 100, false));
	}

	@Test
	@Tag("TestID=VCS-UT-EMJ-006")
	void showsEmojiShortcodesOnHoverWithoutMakingEmojiImagesInteractive() {
		String discordEmojiUrl = DiscordEmoji.imageUrl("123456789012345678", false);
		String unicodeEmojiUrl = UnicodeEmoji.imageUrl("💀");
		String watermelonEmojiUrl = UnicodeEmoji.imageUrl("🍉");
		String imageUrl = "https://example.com/image.png";

		assertEquals(":123456789012345678:", EmojiRenderLayout.hoverTextForImageUrl(discordEmojiUrl));
		assertEquals(":skull:", EmojiRenderLayout.hoverTextForImageUrl(unicodeEmojiUrl));
		assertEquals(":watermelon:", EmojiRenderLayout.hoverTextForImageUrl(watermelonEmojiUrl));
		assertNull(EmojiRenderLayout.hoverTextForImageUrl(imageUrl));
		assertFalse(EmojiRenderLayout.shouldCreateMediaHitbox(discordEmojiUrl));
		assertFalse(EmojiRenderLayout.shouldCreateMediaHitbox(unicodeEmojiUrl));
		assertTrue(EmojiRenderLayout.shouldCreateMediaHitbox(imageUrl));
	}
}