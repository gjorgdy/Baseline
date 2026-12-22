package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.protocol.DiscordEmoji;
import eu.hexasis.baseline.protocol.UnicodeEmoji;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class EmojiChatInputTest {
	@Test
	@Tag("TestID=VCS-UT-EMJ-014")
	void insertsUnicodeEmojiAsItsShortcode() {
		String watermelon = "\uD83C\uDF49";

		assertEquals(":watermelon:",
				EmojiRenderLayout.chatInputForImageUrl(UnicodeEmoji.imageUrl(watermelon), ":watermelon:"));
	}

	@Test
	@Tag("TestID=VCS-UT-EMJ-015")
	void insertsNamedDiscordEmojiUsingItsShortcode() {
		String emojiUrl = DiscordEmoji.imageUrl("12345678901234567", false);

		assertEquals(":watermelon:",
				EmojiRenderLayout.chatInputForImageUrl(emojiUrl, ":watermelon:"));
		assertNull(EmojiRenderLayout.chatInputForImageUrl(emojiUrl, ":a:"));
	}
}