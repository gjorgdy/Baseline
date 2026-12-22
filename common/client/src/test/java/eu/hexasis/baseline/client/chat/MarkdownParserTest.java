package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class MarkdownParserTest {
	@Test
	@Tag("TestID=VCS-UT-MD-001")
	void parsesMarkdownStylesAndLinksForLocalChat() {
		List<MarkdownParser.Segment> segments = MarkdownParser.parse(
				"**bold** and [site](https://example.com) https://example.org");

		assertTrue(segments.stream().anyMatch(segment -> segment.text().equals("bold") && segment.bold()));
		assertTrue(segments.stream().anyMatch(segment -> segment.text().equals("site")
				&& "https://example.com".equals(segment.link())));
		assertTrue(segments.stream().anyMatch(segment -> segment.text().equals("https://example.org")
				&& "https://example.org".equals(segment.link())));
		assertEquals("bold and site https://example.org",
				segments.stream().map(MarkdownParser.Segment::text).reduce("", String::concat));
	}

	@Test
	@Tag("TestID=VCS-UT-MD-002")
	void parsesDiscordEmojiMarkersAsReadableLinkedLabels() {
		String imageUrl = "https://cdn.discordapp.com/emojis/123456789012345678.png?size=64";
		List<MarkdownParser.Segment> segments = MarkdownParser.parse("[:wave:](" + imageUrl + ")");

		assertEquals(1, segments.size());
		assertEquals(":wave:", segments.getFirst().text());
		assertEquals(imageUrl, segments.getFirst().link());
	}

	@Test
	@Tag("TestID=VCS-UT-MD-003")
	void parsesDiscordStickerMarkersAsReadableLinkedLabels() {
		String imageUrl = "https://cdn.discordapp.com/stickers/123456789012345678.png?size=256";
		List<MarkdownParser.Segment> segments = MarkdownParser.parse("[[sticker_cool_dog]](" + imageUrl + ")");

		assertEquals(1, segments.size());
		assertEquals("[sticker_cool_dog]", segments.getFirst().text());
		assertEquals(imageUrl, segments.getFirst().link());
	}

	@Test
	@Tag("TestID=VCS-UT-MD-004")
	void parsesLinkedMediaFilenameMarkers() {
		String imageUrl = "https://cdn.discordapp.com/attachments/123/456/image.png";
		List<MarkdownParser.Segment> segments = MarkdownParser.parse("[[image.png]](" + imageUrl + ")");

		assertEquals(1, segments.size());
		assertEquals("[image.png]", segments.getFirst().text());
		assertEquals(imageUrl, segments.getFirst().link());
	}

	@Test
	@Tag("TestID=VCS-UT-MD-005")
	void rendersUnicodeEmojiAsTwemojiLinksButLeavesCodeSpansUntouched() {
		List<MarkdownParser.Segment> segments = MarkdownParser.parse("Good 💀 and `💀`");

		assertTrue(segments.stream().anyMatch(segment -> segment.text().equals(":skull:")
				&& segment.link() != null && segment.link().contains("/1f480.png#baseline-emoji=1f480")));
		assertTrue(segments.stream().anyMatch(segment -> segment.text().equals("💀") && segment.link() == null));
	}
}