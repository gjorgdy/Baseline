package eu.hexasis.baseline.protocol;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UnicodeEmojiTest {
	@Test
	@Tag("TestID=VCS-UT-UNI-001")
	void roundTripsUnicodePresentationSelectorsThroughPinnedTwemojiUrls() {
		String emoji = "❤️";
		String imageUrl = UnicodeEmoji.imageUrl(emoji);

		assertTrue(imageUrl.endsWith("/2764.png#baseline-emoji=2764-fe0f"));
		assertEquals(emoji, UnicodeEmoji.unicodeFromImageUrl(imageUrl));
		assertTrue(UnicodeEmoji.isLink(":heart:", imageUrl));
	}

	@Test
	@Tag("TestID=VCS-UT-UNI-002")
	void rejectsUntrustedHostsAndAssetPathsThatDoNotMatchTheirUnicodeMarker() {
		String imageUrl = UnicodeEmoji.imageUrl("💀");

		assertFalse(UnicodeEmoji.isImageUrl(imageUrl.replace("cdn.jsdelivr.net", "cdn.jsdelivr.net.evil.example")));
		assertFalse(UnicodeEmoji.isImageUrl(imageUrl.replace("baseline-emoji=1f480", "baseline-emoji=1f4a9")));
		assertFalse(UnicodeEmoji.isImageUrl(imageUrl.substring(0, imageUrl.indexOf('#'))));
	}
}