package eu.hexasis.baseline.central;

import eu.hexasis.baseline.client.chat.LinkParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class ChatLinkParserTest {
	@Test
	void findsHttpLinksAndTrimsSentencePunctuation() {
		assertEquals(
				java.util.List.of(
						new LinkParser.Link(4, 23, "https://example.com"),
						new LinkParser.Link(30, 45, "https://www.example.org")),
				LinkParser.findLinks("See https://example.com, then www.example.org!"));
	}

	@Test
	void keepsBalancedPathParenthesesAndRejectsNonHttpSchemes() {
		assertEquals(
				java.util.List.of(new LinkParser.Link(0, 24, "https://example.com/a(b)")),
				LinkParser.findLinks("https://example.com/a(b)"));
		assertEquals(java.util.List.of(), LinkParser.findLinks("javascript:alert(1) ftp://example.com"));
	}
}
