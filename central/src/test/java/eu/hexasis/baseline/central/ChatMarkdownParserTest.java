package eu.hexasis.baseline.central;

import eu.hexasis.baseline.client.ChatMarkdownParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class ChatMarkdownParserTest {
	@Test
	void parsesInlineFormattingAndSpoilers() {
		assertEquals(
				java.util.List.of(
						new ChatMarkdownParser.Segment("bold", 1, null, null, false),
						new ChatMarkdownParser.Segment(" ", 0, null, null, false),
						new ChatMarkdownParser.Segment("italic", 2, null, null, false),
						new ChatMarkdownParser.Segment(" ", 0, null, null, false),
						new ChatMarkdownParser.Segment("underlined", 4, null, null, false),
						new ChatMarkdownParser.Segment(" ", 0, null, null, false),
						new ChatMarkdownParser.Segment("struck", 8, null, null, false),
						new ChatMarkdownParser.Segment(" ", 0, null, null, false),
						new ChatMarkdownParser.Segment("secret", 0, null, null, true)),
				ChatMarkdownParser.parse("**bold** *italic* __underlined__ ~~struck~~ ||secret||"));
	}

	@Test
	void parsesLinksAndBlockFormatting() {
		assertEquals(
				java.util.List.of(
						new ChatMarkdownParser.Segment("• ", 0, 0xAAAAAA, null, false),
						new ChatMarkdownParser.Segment("read ", 0, null, null, false),
						new ChatMarkdownParser.Segment("docs", 4, 0x55AAFF, "https://example.com", false),
						new ChatMarkdownParser.Segment("\n", 0, null, null, false),
						new ChatMarkdownParser.Segment("│ ", 0, 0xAAAAAA, null, false),
						new ChatMarkdownParser.Segment("quoted", 2, 0xAAAAAA, null, false)),
				ChatMarkdownParser.parse("- read [docs](<https://example.com>)\n> quoted"));
	}

	@Test
	void parsesHeadingsCodeAndEscapes() {
		assertEquals(
				java.util.List.of(
						new ChatMarkdownParser.Segment("heading", 1, 0xFFFF55, null, false),
						new ChatMarkdownParser.Segment("\n", 0, null, null, false),
						new ChatMarkdownParser.Segment("literal *not italic*", 0, 0xAAAAAA, null, false),
						new ChatMarkdownParser.Segment("\n*escaped*", 0, null, null, false)),
				ChatMarkdownParser.parse("# heading\n```java\nliteral *not italic*\n```\n\\*escaped\\*"));
	}

	@Test
	void rendersMultilineQuotesAndBareUrls() {
		assertEquals(
				java.util.List.of(
						new ChatMarkdownParser.Segment("│ ", 0, 0xAAAAAA, null, false),
						new ChatMarkdownParser.Segment("first", 2, 0xAAAAAA, null, false),
						new ChatMarkdownParser.Segment("\n", 0, null, null, false),
						new ChatMarkdownParser.Segment("│ ", 0, 0xAAAAAA, null, false),
						new ChatMarkdownParser.Segment("second ", 2, 0xAAAAAA, null, false),
						new ChatMarkdownParser.Segment("https://example.com", 6, 0x55AAFF,
								"https://example.com", false)),
				ChatMarkdownParser.parse(">>> first\nsecond https://example.com"));
	}

	@Test
	void interpretsEscapedNewlinesAsLineBreaks() {
		assertEquals(
				java.util.List.of(
						new ChatMarkdownParser.Segment("first\nsecond", 0, null, null, false)),
				ChatMarkdownParser.parse("first\\nsecond"));
	}
}
