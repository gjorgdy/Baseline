package eu.hexasis.baseline.central;

import eu.hexasis.baseline.client.chat.MarkdownParser;
import eu.hexasis.baseline.client.chat.ImagePreviews;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class ChatMarkdownParserTest {
	@Test
	void parsesInlineFormattingAndSpoilers() {
		assertEquals(
				java.util.List.of(
					new MarkdownParser.Segment("bold", 1, null, null, false),
					new MarkdownParser.Segment(" ", 0, null, null, false),
					new MarkdownParser.Segment("italic", 2, null, null, false),
					new MarkdownParser.Segment(" ", 0, null, null, false),
					new MarkdownParser.Segment("underlined", 4, null, null, false),
					new MarkdownParser.Segment(" ", 0, null, null, false),
					new MarkdownParser.Segment("struck", 8, null, null, false),
					new MarkdownParser.Segment(" ", 0, null, null, false),
					new MarkdownParser.Segment("secret", 0, null, null, true)),
				MarkdownParser.parse("**bold** *italic* __underlined__ ~~struck~~ ||secret||"));
	}

	@Test
	void parsesLinksAndBlockFormatting() {
		assertEquals(
				java.util.List.of(
					new MarkdownParser.Segment("• ", 0, 0xAAAAAA, null, false),
					new MarkdownParser.Segment("read ", 0, null, null, false),
					new MarkdownParser.Segment("docs", 4, 0x55AAFF, "https://example.com", false),
					new MarkdownParser.Segment("\n", 0, null, null, false),
					new MarkdownParser.Segment("│ ", 0, 0xAAAAAA, null, false),
					new MarkdownParser.Segment("quoted", 2, 0xAAAAAA, null, false)),
				MarkdownParser.parse("- read [docs](<https://example.com>)\n> quoted"));
	}

	@Test
	void recognizesStandaloneMaskedImageLinksAfterTheChatSenderPrefix() {
		String link = "[farm](<https://example.com/image.png?token=abc>)";
		assertEquals(
				java.util.List.of(new MarkdownParser.Segment(
						"farm", 4, 0x55AAFF, "https://example.com/image.png?token=abc", false)),
				MarkdownParser.parse(link));
		assertEquals("[S] <Player> ",
				ImagePreviews.standalonePrefix("[S] <Player> farm", "farm"));
		assertNull(ImagePreviews.standalonePrefix("[S] <Player> see farm", "farm"));
	}

	@Test
	void parsesMultipleDiscordImageEmbedLinksWithFilenamesAlongsideMessageText() {
		assertEquals(
				java.util.List.of(
						new MarkdownParser.Segment("See these: ", 0, null, null, false),
						new MarkdownParser.Segment(
								"[first.png]", 4, 0x55AAFF, "https://example.com/first.png", false),
						new MarkdownParser.Segment(" ", 0, null, null, false),
						new MarkdownParser.Segment(
								"[second.png]", 4, 0x55AAFF, "https://example.com/second.png", false),
						new MarkdownParser.Segment(" thanks", 0, null, null, false)),
				MarkdownParser.parse("See these: [[first.png]](https://example.com/first.png) "
						+ "[[second.png]](https://example.com/second.png) thanks"));
	}

	@Test
	void parsesHeadingsCodeAndEscapes() {
		assertEquals(
				java.util.List.of(
						new MarkdownParser.Segment("heading", 1, 0xFFFF55, null, false),
						new MarkdownParser.Segment("\n", 0, null, null, false),
						new MarkdownParser.Segment("literal *not italic*", 0, 0xAAAAAA, null, false),
						new MarkdownParser.Segment("\n*escaped*", 0, null, null, false)),
				MarkdownParser.parse("# heading\n```java\nliteral *not italic*\n```\n\\*escaped\\*"));
	}

	@Test
	void rendersMultilineQuotesAndBareUrls() {
		assertEquals(
				java.util.List.of(
						new MarkdownParser.Segment("│ ", 0, 0xAAAAAA, null, false),
						new MarkdownParser.Segment("first", 2, 0xAAAAAA, null, false),
						new MarkdownParser.Segment("\n", 0, null, null, false),
						new MarkdownParser.Segment("│ ", 0, 0xAAAAAA, null, false),
						new MarkdownParser.Segment("second ", 2, 0xAAAAAA, null, false),
						new MarkdownParser.Segment("https://example.com", 6, 0x55AAFF,
								"https://example.com", false)),
				MarkdownParser.parse(">>> first\nsecond https://example.com"));
	}

	@Test
	void interpretsEscapedNewlinesAsLineBreaks() {
		assertEquals(
				java.util.List.of(
						new MarkdownParser.Segment("first\nsecond", 0, null, null, false)),
				MarkdownParser.parse("first\\nsecond"));
	}
}
