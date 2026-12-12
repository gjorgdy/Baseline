package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class AdvancementMessageTypeTest {
	@Test
	@Tag("TestID=VCS-UT-EVT-003")
	void mapsVanillaFramesToTheirRecapTranslationAndColor() {
		assertType(AdvancementMessageType.TASK, "TASK", "Advancement earned",
				"chat.type.advancement.task", 0x55FF55);
		assertType(AdvancementMessageType.GOAL, "GOAL", "Goal reached",
				"chat.type.advancement.goal", 0x55FF55);
		assertType(AdvancementMessageType.CHALLENGE, "CHALLENGE", "Challenge completed",
				"chat.type.advancement.challenge", 0xAA00AA);
	}

	private static void assertType(
			AdvancementMessageType expected, String frameName, String eventTitle, String translationKey, int chatColor) {
		AdvancementMessageType type = AdvancementMessageType.fromFrameName(frameName);
		assertEquals(expected, type);
		assertEquals(eventTitle, type.eventTitle());
		assertEquals(translationKey, type.translationKey());
		assertEquals(chatColor, type.chatColor());
		assertEquals(expected, AdvancementMessageType.fromEventTitle(eventTitle).orElseThrow());
	}
}