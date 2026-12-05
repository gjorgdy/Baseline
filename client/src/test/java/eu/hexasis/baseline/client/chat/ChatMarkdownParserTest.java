package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ChatMarkdownParserTest {
	@Test
	@Tag("TestID=VCS-UT-MD-001")
	void parsesMarkdownStylesAndLinksForLocalChat() {
		List<ChatMarkdownParser.Segment> segments = ChatMarkdownParser.parse(
				"**bold** and [site](https://example.com) https://example.org");

		assertTrue(segments.stream().anyMatch(segment -> segment.text().equals("bold") && segment.bold()));
		assertTrue(segments.stream().anyMatch(segment -> segment.text().equals("site")
				&& "https://example.com".equals(segment.link())));
		assertTrue(segments.stream().anyMatch(segment -> segment.text().equals("https://example.org")
				&& "https://example.org".equals(segment.link())));
		assertEquals("bold and site https://example.org",
				segments.stream().map(ChatMarkdownParser.Segment::text).reduce("", String::concat));
	}
}