package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BaselineMentionRenderingTest {
	@Test
	@Tag("TestID=VCS-UT-MNT-011")
	void keepsBaselineNameTagsAsPlainChatText() {
		var segments = MarkdownParser.parse("Hello @Alex!");

		assertEquals("Hello @Alex!", segments.stream().map(MarkdownParser.Segment::text)
				.collect(Collectors.joining()));
		assertTrue(segments.stream().noneMatch(MarkdownParser.Segment::underlined));
	}

	@Test
	@Tag("TestID=VCS-UT-MNC-004")
	void colorsOnlyCompleteKnownMentionsAndPreservesMarkdownStyles() {
		var segments = MarkdownParser.parse(
				"**@Alex** mail@Alex.example @Alexander", Map.of("Alex", "#55AAFF"));
		var mention = segments.stream().filter(segment -> segment.text().equals("@Alex"))
				.findFirst().orElseThrow();

		assertEquals(0x55AAFF, mention.color());
		assertTrue(mention.bold());
		assertTrue(segments.stream().noneMatch(segment -> segment.text().contains("mail@Alex.example")
				&& Integer.valueOf(0x55AAFF).equals(segment.color())));
		assertTrue(segments.stream().noneMatch(segment -> segment.text().contains("@Alexander")
				&& Integer.valueOf(0x55AAFF).equals(segment.color())));
		assertEquals("@Alex mail@Alex.example @Alexander", segments.stream()
				.map(MarkdownParser.Segment::text).collect(Collectors.joining()));
	}
}