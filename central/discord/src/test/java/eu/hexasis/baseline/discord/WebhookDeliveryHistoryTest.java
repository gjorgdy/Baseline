package eu.hexasis.baseline.discord;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class WebhookDeliveryHistoryTest {
	@Test
	@Tag("TestID=VCS-UT-WBH-001")
	void recordsPendingRetriesDeliveryAndPermanentRejectionsWithoutMessageBodies() {
		WebhookDeliveryHistory history = new WebhookDeliveryHistory();
		long deliveryId = history.begin("Chat", "survival/general");
		history.retrying(deliveryId, 2, "Temporary network failure; retrying automatically.");

		WebhookDeliverySnapshot retrying = history.recent().getFirst();
		assertEquals("retrying", retrying.status());
		assertEquals(2, retrying.attemptCount());
		assertTrue(retrying.attemptHistory().getLast().contains("attempt 2 scheduled"));
		assertFalse(retrying.toString().contains("message body"));
		assertThrows(UnsupportedOperationException.class,
				() -> retrying.attemptHistory().add("unexpected"));

		history.delivered(deliveryId, 2);
		assertEquals("delivered", history.recent().getFirst().status());

		long rejectedId = history.begin("Event", "creative/events");
		history.rejected(rejectedId, 1, "The bot lacks Send Messages permission.");
		assertEquals("rejected", history.recent().getFirst().status());
		assertTrue(history.recent().getFirst().diagnostic().contains("permission"));
	}
}