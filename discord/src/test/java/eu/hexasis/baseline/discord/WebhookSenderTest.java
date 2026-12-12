package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineEvent;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class WebhookSenderTest {
	@Test
	@Tag("TestID:VCS-UT-DIS-018")
	void preservesAdvancementTypeInDiscordEmbedTitle() {
		assertEmbedTitle("Advancement earned");
		assertEmbedTitle("Goal reached");
		assertEmbedTitle("Challenge completed");
	}

	private static void assertEmbedTitle(String advancementType) {
		BaselineEvent event = new BaselineEvent(
				"survival", "Survival", "global", 0x55FF55, advancementType,
				null, null, "## A New Beginning\nDescription", "Alex");

		assertEquals(advancementType,
				WebhookSender.createEventEmbed(event, "https://example.com/avatar.png").getTitle());
	}
}