package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.client.mention.MentionDirectory;
import eu.hexasis.baseline.protocol.BaselineUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BaselineMentionRenderingTest {
	private static final BaselineUser ALEX = new BaselineUser(
			UUID.fromString("00000000-0000-0000-0000-000000000001"), "Alex",
			Map.of("discord", "123456789012345678", "minecraft", "00000000-0000-0000-0000-000000000001"));

	@AfterEach
	void clearMentionDirectory() {
		MentionDirectory.clear();
	}

	@Test
	@Tag("TestID=VCS-UT-MNT-011")
	void parsesKnownBaselineTagsAsUnderlinedAccountSegmentsWithTooltipDetails() {
		MentionDirectory.replace(List.of(ALEX));

		MarkdownParser.Segment mention = MarkdownParser.parse("Hello @Alex!").stream()
				.filter(segment -> segment.mentionAccountId() != null).findFirst().orElseThrow();

		assertEquals("@Alex", mention.text());
		assertEquals(ALEX.id(), mention.mentionAccountId());
		assertTrue(mention.underlined());
		String tooltipText = MentionDirectory.tooltipText(mention.mentionAccountId());
		assertNotNull(tooltipText);
		assertTrue(tooltipText.contains("Baseline user: Alex"));
		assertTrue(tooltipText.contains("Discord ID: 123456789012345678"));
		assertTrue(tooltipText.contains("Minecraft UUID: 00000000-0000-0000-0000-000000000001"));
	}
}