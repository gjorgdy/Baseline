package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.protocol.BaselineDiscordEmoji;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class EmojiCompletionStateTest {
	@Test
	@Tag("TestID=VCS-UT-EMJ-001")
	void suggestsEmojiAliasesWithTheirUnicodeValues() {
		EmojiCompletionState state = new EmojiCompletionState();
		String input = "hello :sku";

		state.update(input, input.length());

		assertTrue(state.isVisible());
		assertTrue(state.suggestions().stream()
				.anyMatch(suggestion -> suggestion.alias().equals("skull") && suggestion.unicode().equals("💀")));
	}

	@Test
	@Tag("TestID=VCS-UT-EMJ-002")
	void replacesCompletedKnownShortcodesAndPreservesSurroundingText() {
		EmojiCompletionState state = new EmojiCompletionState();
		String input = "hello :skull:!";

		assertEquals("hello 💀!", state.replaceCompletedEmojiAtCursor(input, input.indexOf('!')));
		assertNull(state.replaceCompletedEmojiAtCursor("hello :unknown:", "hello :unknown:".length()));
	}

	@Test
	@Tag("TestID=VCS-UT-EMJ-003")
	void ignoresAliasesEmbeddedInWordsAndShortcodesOutsideTheCursor() {
		EmojiCompletionState state = new EmojiCompletionState();
		String embeddedToken = "word:sku";

		state.update(embeddedToken, embeddedToken.length());

		assertFalse(state.isVisible());
		assertNull(state.replaceCompletedEmojiAtCursor("hello :skull:!", "hello :skull:!".length()));
	}

	@Test
	@Tag("TestID=VCS-UT-GDE-003")
	void offersAndReplacesGuildEmojiShortcodesWhenARegistrySnapshotIsPresent() {
		BaselineDiscordEmoji emoji = new BaselineDiscordEmoji("party_wave", "123456789012345678", true);
		EmojiCompletionState state = new EmojiCompletionState();
		String input = ":party_w";

		try {
			state.update(input, input.length());
			assertFalse(state.suggestions().stream().anyMatch(suggestion -> suggestion.alias().equals("party_wave")));

			DiscordGuildEmojiRegistry.replaceSnapshot(List.of(emoji));
			state.update(input, input.length());

			assertTrue(state.suggestions().stream().anyMatch(suggestion -> suggestion.alias().equals("party_wave")));
			assertEquals("[:party_wave:](https://cdn.discordapp.com/emojis/123456789012345678.gif?size=64)",
					state.replaceCompletedEmojiAtCursor(":party_wave:", ":party_wave:".length()));
		} finally {
			DiscordGuildEmojiRegistry.clear();
		}
	}
}