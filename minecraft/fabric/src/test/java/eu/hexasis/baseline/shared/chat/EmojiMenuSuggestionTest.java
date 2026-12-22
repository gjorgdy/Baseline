package eu.hexasis.baseline.shared.chat;

import com.mojang.brigadier.context.StringRange;
import eu.hexasis.baseline.client.chat.EmojiCompletion;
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
}