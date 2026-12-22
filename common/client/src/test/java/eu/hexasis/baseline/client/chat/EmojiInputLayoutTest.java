package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.protocol.DiscordEmoji;
import eu.hexasis.baseline.protocol.UnicodeEmoji;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmojiInputLayoutTest {
	@Test
	@Tag("TestID=VCS-UT-EMJ-018")
	void findsUnicodeAndDiscordEmojiArtworkRangesInInput() {
		String watermelon = "\uD83C\uDF49";
		String discordUrl = DiscordEmoji.imageUrl("12345678901234567", true);
		String discordMarker = "[:party_wave:](" + discordUrl + ")";
		String input = "x" + watermelon + " " + discordMarker + "!";

		List<EmojiInputImage> images = EmojiInputLayout.findImages(input);

		assertEquals(2, images.size());
		assertEquals(new EmojiInputImage(1, 1 + watermelon.length(), UnicodeEmoji.imageUrl(watermelon)),
				images.getFirst());
		int discordStart = 1 + watermelon.length() + 1;
		assertEquals(new EmojiInputImage(discordStart, discordStart + discordMarker.length(), discordUrl),
				images.getLast());
	}

	@Test
	@Tag("TestID=VCS-UT-EMJ-019")
	void ignoresUnvalidatedEmojiLinksAndPlainShortcodes() {
		String input = "[:party_wave:](https://example.com/party.png) :party_wave:";

		assertTrue(EmojiInputLayout.findImages(input).isEmpty());
	}

}