package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AdvancementCompletionPolicyTest {
	@Test
	@Tag("TestID=VCS-UT-EVT-004")
	void publishesOnlyWhenAwardTransitionsAdvancementToComplete() {
		assertTrue(AdvancementCompletionPolicy.shouldPublishNewlyCompletedEvent(true, false, true));
		assertFalse(AdvancementCompletionPolicy.shouldPublishNewlyCompletedEvent(true, true, true));
		assertFalse(AdvancementCompletionPolicy.shouldPublishNewlyCompletedEvent(false, false, true));
		assertFalse(AdvancementCompletionPolicy.shouldPublishNewlyCompletedEvent(true, false, false));
	}
}