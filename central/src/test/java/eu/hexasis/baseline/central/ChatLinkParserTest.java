package eu.hexasis.baseline.central;

import eu.hexasis.baseline.client.chat.ChatLinkParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class ChatLinkParserTest {
	@Test
	void findsHttpLinksAndTrimsSentencePunctuation() {
		assertEquals(
				java.util.List.of(
						new ChatLinkParser.Link(4, 23, "https://example.com"),
						new ChatLinkParser.Link(30, 45, "https://www.example.org")),
				ChatLinkParser.findLinks("See https://example.com, then www.example.org!"));
	}

	@Test
	void keepsBalancedPathParenthesesAndRejectsNonHttpSchemes() {
		assertEquals(
				java.util.List.of(new ChatLinkParser.Link(0, 24, "https://example.com/a(b)")),
				ChatLinkParser.findLinks("https://example.com/a(b)"));
		assertEquals(java.util.List.of(), ChatLinkParser.findLinks("javascript:alert(1) ftp://example.com"));
	}
}
