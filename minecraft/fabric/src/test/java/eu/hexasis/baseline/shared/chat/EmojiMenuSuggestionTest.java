package eu.hexasis.baseline.shared.chat;

import com.mojang.brigadier.context.StringRange;
import eu.hexasis.baseline.client.chat.EmojiCompletion;
import eu.hexasis.baseline.protocol.DiscordEmoji;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class EmojiMenuSuggestionTest {
	@Test
	@Tag("TestID=VCS-UT-EMJ-004")
	void displaysTheEmojiBesideItsShortcodeAndAppliesOnlyTheUnicodeCharacter() {
		EmojiMenuSuggestion suggestion = new EmojiMenuSuggestion(
				StringRange.between(2, 9), new EmojiCompletion("skull", "💀"));

		assertEquals("💀 :skull:", suggestion.getText());
		assertEquals("a 💀 z", suggestion.apply("a :skull: z"));
	}

	@Test
	@Tag("TestID=VCS-UT-EMJ-009")
	void reservesAnIconSlotForDiscordEmojiAndExposesItsImageUrl() {
		String imageUrl = DiscordEmoji.imageUrl("123456789012345678", false);
		EmojiMenuSuggestion suggestion = new EmojiMenuSuggestion(
				StringRange.between(0, 7), new EmojiCompletion("party", null, imageUrl));

		assertEquals("   :party:", suggestion.getText());
		assertEquals(imageUrl, suggestion.imageUrl());
		assertEquals("[:party:](" + imageUrl + ")", suggestion.apply(":party:"));
	}
}