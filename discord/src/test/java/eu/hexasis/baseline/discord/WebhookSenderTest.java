package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineEvent;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class WebhookSenderTest {
	@Test
	@Tag("TestID=VCS-UT-DIS-018")
	void formatsAdvancementEmbedTitlesInThirdPerson() {
		assertEmbedTitle("Advancement earned", "Alex has made the advancement");
		assertEmbedTitle("Goal reached", "Alex has reached the goal");
		assertEmbedTitle("Challenge completed", "Alex has completed the challenge");

		BaselineEvent legacyEvent = new BaselineEvent(
				"survival", "Survival", "global", 0x55FF55, "Advancement earned",
				null, null, "Alex earned Stone Age");
		assertEquals("Alex has made the advancement",
				WebhookSender.createEventEmbed(legacyEvent, "https://example.com/avatar.png").getTitle());
	}

	private static void assertEmbedTitle(String advancementType, String expectedTitle) {
		BaselineEvent event = new BaselineEvent(
				"survival", "Survival", "global", 0x55FF55, advancementType,
				null, null, "## A New Beginning\nDescription", "Alex");

		var embed = WebhookSender.createEventEmbed(event, "https://example.com/avatar.png");
		assertEquals(expectedTitle, embed.getTitle());
		assertEquals("## A New Beginning\nDescription", embed.getDescription());
	}
}