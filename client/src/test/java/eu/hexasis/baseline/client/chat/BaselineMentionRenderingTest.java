package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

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
}