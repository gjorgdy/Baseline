package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class AdvancementMessageTypeTest {
	@Test
	@Tag("TestID=VCS-UT-EVT-003")
	void mapsVanillaFramesToTheirRecapTranslation() {
		assertType(AdvancementMessageType.TASK, "TASK", "Advancement earned",
				"chat.type.advancement.task");
		assertType(AdvancementMessageType.GOAL, "GOAL", "Goal reached",
				"chat.type.advancement.goal");
		assertType(AdvancementMessageType.CHALLENGE, "CHALLENGE", "Challenge completed",
				"chat.type.advancement.challenge");
	}

	private static void assertType(
			AdvancementMessageType expected, String frameName, String eventTitle, String translationKey) {
		AdvancementMessageType type = AdvancementMessageType.fromFrameName(frameName);
		assertEquals(expected, type);
		assertEquals(eventTitle, type.eventTitle());
		assertEquals(translationKey, type.translationKey());
		assertEquals(expected, AdvancementMessageType.fromEventTitle(eventTitle).orElseThrow());
	}
}