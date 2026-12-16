package eu.hexasis.baseline.protocol;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DiscordEmojiTest {
	private static final String EMOJI_ID = "123456789012345678";

	@Test
	@Tag("TestID=VCS-UT-EMO-001")
	void createsReadableStaticAndAnimatedEmojiLinks() {
		assertEquals("[:wave:](https://cdn.discordapp.com/emojis/" + EMOJI_ID + ".png?size=64)",
				DiscordEmoji.link("wave", EMOJI_ID, false));
		assertEquals("[:dance:](https://cdn.discordapp.com/emojis/" + EMOJI_ID + ".gif?size=64)",
				DiscordEmoji.link("dance", EMOJI_ID, true));
	}

	@Test
	@Tag("TestID=VCS-UT-EMO-002")
	void recognizesOnlyTrustedDiscordEmojiImageLinks() {
		assertTrue(DiscordEmoji.isLink(":wave:",
				"https://cdn.discordapp.com/emojis/" + EMOJI_ID + ".png?size=64"));
		assertFalse(DiscordEmoji.isLink(":wave:", "https://example.com/" + EMOJI_ID + ".png"));
		assertFalse(DiscordEmoji.isLink(":wave:",
				"https://cdn.discordapp.com.evil.example/emojis/" + EMOJI_ID + ".png"));
		assertFalse(DiscordEmoji.isLink(":wave:",
				"https://cdn.discordapp.com/emojis/" + EMOJI_ID + ".svg"));
	}

	@Test
	@Tag("TestID=VCS-UT-EMO-003")
	void identifiesMessagesContainingOnlyOneEmojiAfterTheSenderPrefix() {
		String message = "[G] <Alex> :wave:";
		int emojiStart = message.indexOf(":wave:");

		assertTrue(DiscordEmoji.isOnlyEmojiMessage(message, emojiStart, message.length()));
		assertFalse(DiscordEmoji.isOnlyEmojiMessage(message + " hello", emojiStart, emojiStart + 6));
		assertFalse(DiscordEmoji.isOnlyEmojiMessage(":wave:", 0, 6));
	}
}